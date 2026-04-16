#!/usr/bin/env python3
"""
使用大模型生成候选人档案 JSON，经 Java 公开注册接口写入：
users + resumes + candidate_profiles（与 CandidateRecommendTextBuilder 字段一致）。

依赖：algorithm-python/.env 中 OPENAI_API_KEY、JAVA_BACKEND_URL、MODEL_NAME；
密码：SEED_CANDIDATE_PASSWORD（默认 SeedCand123!，仅开发环境）。

用法：
  python scripts/generate_candidates.py --count 500
  python scripts/generate_candidates.py --count 3 --dry-run
  python scripts/generate_candidates.py --count 100 --start-index 200
  python scripts/generate_candidates.py --no-log-file   # 不写 logs/generate_candidates.log
"""

from __future__ import annotations

import argparse
import json
import logging
import os
import re
import sys
import time
from pathlib import Path

import requests
from dotenv import load_dotenv

ROOT = Path(__file__).resolve().parents[1]
load_dotenv(ROOT / ".env")

LOG = logging.getLogger("generate_candidates")


def setup_logging(log_file: Path | None) -> None:
    """控制台 + 可选 UTF-8 文件（追加）。"""
    LOG.handlers.clear()
    LOG.setLevel(logging.INFO)
    fmt = logging.Formatter("%(asctime)s %(levelname)s %(message)s", datefmt="%Y-%m-%d %H:%M:%S")
    ch = logging.StreamHandler(sys.stdout)
    ch.setFormatter(fmt)
    LOG.addHandler(ch)
    if log_file is not None:
        log_file.parent.mkdir(parents=True, exist_ok=True)
        fh = logging.FileHandler(log_file, encoding="utf-8", mode="a")
        fh.setFormatter(fmt)
        LOG.addHandler(fh)


def build_chat_completions_url(base: str) -> str:
    b = (base or "").strip().rstrip("/")
    if not b:
        b = "https://api.openai.com/v1"
    if b.endswith("/chat/completions"):
        return b
    if b.endswith("/v1"):
        return f"{b}/chat/completions"
    return f"{b}/v1/chat/completions"


def extract_json_array(text: str) -> list:
    """解析模型输出为 JSON 数组；兼容前后说明文字、markdown 代码块、包裹在对象里的 items。"""
    text = text.strip()
    m = re.search(r"```(?:json)?\s*([\s\S]*?)```", text)
    if m:
        text = m.group(1).strip()
    # 从第一个 [ 起用 raw_decode，忽略尾部废话
    start = text.find("[")
    if start >= 0:
        try:
            arr, _ = json.JSONDecoder().raw_decode(text[start:])
            if isinstance(arr, list):
                return arr
        except json.JSONDecodeError:
            pass
    # 整段解析
    try:
        parsed = json.loads(text)
    except json.JSONDecodeError as e:
        raise ValueError(f"无法解析为 JSON: {e}") from e
    if isinstance(parsed, list):
        return parsed
    if isinstance(parsed, dict):
        for key in ("items", "candidates", "profiles", "data", "list"):
            v = parsed.get(key)
            if isinstance(v, list):
                return v
    raise ValueError("模型返回不是 JSON 数组（也不是含 items/candidates 的对象）")


def normalize_profile(obj: dict) -> dict:
    """与 UpsertResumeRequest / UpsertCandidateProfileRequest 对齐（camelCase JSON）。"""
    title = (obj.get("resumeTitle") or obj.get("title") or "求职简历").strip()[:512]
    summary = (obj.get("resumeSummary") or obj.get("summaryText") or "").strip()[:2000]
    full_text = (obj.get("resumeFullText") or obj.get("fullText") or "").strip()
    if len(full_text) < 80:
        raise ValueError("resumeFullText 过短")
    city = (obj.get("expectedCity") or obj.get("expected_city") or "北京").strip()[:128]
    ind = (obj.get("expectedIndustry") or obj.get("expected_industry") or "互联网").strip()[:128]
    years = (obj.get("yearsExperience") or obj.get("years_experience") or "3-5年").strip()[:32]
    smin = obj.get("expectedSalaryMin") or obj.get("expected_salary_min")
    smax = obj.get("expectedSalaryMax") or obj.get("expected_salary_max")
    try:
        smin_i = int(smin) if smin is not None else 15000
    except (TypeError, ValueError):
        smin_i = 15000
    try:
        smax_i = int(smax) if smax is not None else 35000
    except (TypeError, ValueError):
        smax_i = 35000
    if smin_i > smax_i:
        smin_i, smax_i = smax_i, smin_i
    display = (obj.get("displayName") or obj.get("display_name") or "候选人").strip()[:128]
    return {
        "displayName": display,
        "resume": {
            "title": title,
            "summaryText": summary,
            "fullText": full_text[:50000],
        },
        "profile": {
            "expectedCity": city,
            "expectedIndustry": ind,
            "yearsExperience": years,
            "expectedSalaryMin": smin_i,
            "expectedSalaryMax": smax_i,
        },
    }


def _token_from_auth_json(data: dict) -> str | None:
    return (
        data.get("token")
        or data.get("accessToken")
        or data.get("access_token")
    )


def register_or_login(
    sess: requests.Session,
    java_url: str,
    email: str,
    password: str,
    display_name: str,
) -> str | None:
    """返回 Bearer token；失败返回 None。"""
    reg_url = java_url.rstrip("/") + "/api/v1/auth/register"
    body = {
        "email": email,
        "password": password,
        "role": "CANDIDATE",
        "displayName": display_name,
    }
    r = sess.post(reg_url, json=body, timeout=60)
    if r.status_code == 409:
        login_url = java_url.rstrip("/") + "/api/v1/auth/login"
        lr = sess.post(
            login_url,
            json={"email": email, "password": password},
            timeout=60,
        )
        if lr.status_code != 200:
            LOG.warning("已存在且登录失败 %s: %s %s", email, lr.status_code, lr.text[:200])
            return None
        tok = _token_from_auth_json(lr.json())
        if not tok:
            LOG.warning("登录响应无 token 字段: %s", lr.text[:300])
        return tok
    if r.status_code != 200:
        LOG.warning("注册失败 %s: %s %s", email, r.status_code, r.text[:300])
        return None
    tok = _token_from_auth_json(r.json())
    if not tok:
        LOG.warning("注册响应无 token 字段: %s", r.text[:300])
    return tok


def sample_profile_for_index(idx: int) -> dict:
    """不调用大模型时的内置档案（用于验证 Java 与库表）。"""
    cities = ["北京", "上海", "深圳", "杭州", "成都", "广州", "南京", "武汉"]
    industries = ["互联网", "金融科技", "企业服务", "电商", "智能制造", "教育科技"]
    city = cities[(idx - 1) % len(cities)]
    ind = industries[(idx - 1) % len(industries)]
    long_body = (
        f"本人为计算机相关专业背景，编号 {idx:05d} 档案。\n"
        "熟练掌握 Java、Spring Boot、MySQL、Redis；了解分布式与消息队列；"
        "参与过微服务拆分、接口设计与性能调优；熟悉 Git、Linux 与容器化部署。\n"
        "项目经历：企业级订单与支付子系统，负责核心接口与数据一致性方案；"
        "高并发场景下缓存与限流实践；与产品、测试协作交付迭代。\n"
        "期望加入技术驱动团队，持续学习云原生与可观测性实践。"
    )
    return {
        "displayName": f"种子候选人{idx:05d}",
        "resumeTitle": "软件开发工程师",
        "resumeSummary": f"后端开发，期望{city}，{ind}方向。",
        "resumeFullText": long_body,
        "expectedCity": city,
        "expectedIndustry": ind,
        "yearsExperience": ["应届", "1-3年", "3-5年", "5-10年"][(idx - 1) % 4],
        "expectedSalaryMin": 12000 + (idx % 7) * 1000,
        "expectedSalaryMax": 28000 + (idx % 11) * 1000,
    }


def probe_java(java_url: str, timeout: float = 5.0) -> bool:
    """检查 Java 是否可访问（/api/health）。"""
    try:
        u = java_url.rstrip("/") + "/api/health"
        r = requests.get(u, timeout=timeout)
        return r.status_code == 200
    except OSError as e:
        LOG.warning("无法连接 Java (%s): %s", java_url, e)
        return False


def put_resume_profile(sess: requests.Session, java_url: str, token: str, resume: dict, profile: dict) -> bool:
    h = {"Authorization": f"Bearer {token}", "Content-Type": "application/json"}
    ru = java_url.rstrip("/") + "/api/v1/me/resume"
    pu = java_url.rstrip("/") + "/api/v1/me/candidate-profile"
    r1 = sess.put(ru, headers=h, json=resume, timeout=60)
    if r1.status_code != 200:
        LOG.warning("resume 失败: %s %s", r1.status_code, r1.text[:200])
        return False
    r2 = sess.put(pu, headers=h, json=profile, timeout=60)
    if r2.status_code != 200:
        LOG.warning("profile 失败: %s %s", r2.status_code, r2.text[:200])
        return False
    return True


def main() -> int:
    ap = argparse.ArgumentParser(description="LLM 生成候选人种子并写入 Java")
    ap.add_argument("--count", type=int, default=500, help="目标人数")
    ap.add_argument("--batch", type=int, default=25, help="每批调用模型生成的条数")
    ap.add_argument("--start-index", type=int, default=1, help="邮箱序号 seed-cand-{index} 起始")
    ap.add_argument("--dry-run", action="store_true", help="只打印首批模型 JSON，不写库")
    ap.add_argument(
        "--use-sample-data",
        action="store_true",
        help="不调用大模型，用内置简历文本写入（需 Java；适合无 OPENAI_API_KEY 时验证入库）",
    )
    ap.add_argument("--timeout", type=int, default=180, help="单次大模型请求超时秒数")
    ap.add_argument("--sleep", type=float, default=0.15, help="每人写入后休眠秒数")
    default_log = ROOT / "logs" / "generate_candidates.log"
    ap.add_argument(
        "--log-file",
        type=str,
        default=str(default_log),
        help=f"运行日志路径（UTF-8 追加），默认: {default_log}",
    )
    ap.add_argument("--no-log-file", action="store_true", help="不写日志文件，仅控制台输出")
    args = ap.parse_args()

    log_path: Path | None = None if args.no_log_file else Path(args.log_file).resolve()
    setup_logging(log_path)
    if log_path is not None:
        LOG.info("日志文件: %s", log_path)

    if args.count < 1 or args.batch < 1:
        LOG.error("count/batch 须为正整数")
        return 1

    api_key = os.getenv("OPENAI_API_KEY", "").strip()
    model = os.getenv("MODEL_NAME") or os.getenv("OPENAI_MODEL") or "gpt-4o-mini"
    logical_base = (os.getenv("OPENAI_API_BASE") or "").strip().rstrip("/")
    if not logical_base:
        logical_base = "https://api.openai.com/v1"
    java_url = os.getenv("JAVA_BACKEND_URL", "http://localhost:8080").strip()
    password = os.getenv("SEED_CANDIDATE_PASSWORD", "SeedCand123!").strip()
    if len(password) < 6:
        LOG.error("SEED_CANDIDATE_PASSWORD 长度须 ≥6")
        return 1

    if not api_key and not args.dry_run and not args.use_sample_data:
        LOG.error("请配置 OPENAI_API_KEY，或使用 --dry-run / --use-sample-data（见 README）")
        return 1

    sess = requests.Session()
    sess.trust_env = False

    LOG.info(
        "开始: JAVA_BACKEND_URL=%s count=%s start-index=%s dry-run=%s use-sample-data=%s batch=%s",
        java_url,
        args.count,
        args.start_index,
        args.dry_run,
        args.use_sample_data,
        args.batch,
    )

    # —— 仅内置数据，不调大模型 ——
    if args.use_sample_data:
        if not probe_java(java_url):
            LOG.error("Java 不可达，中止")
            return 1
        done = 0
        idx = args.start_index
        while done < args.count:
            item = sample_profile_for_index(idx)
            email = f"seed-cand-{idx:05d}@jobs.local"
            try:
                norm = normalize_profile(item)
            except ValueError as e:
                LOG.warning("跳过 %s: %s", email, e)
                idx += 1
                continue
            token = register_or_login(sess, java_url, email, password, norm["displayName"])
            if not token:
                idx += 1
                continue
            ok = put_resume_profile(sess, java_url, token, norm["resume"], norm["profile"])
            if ok:
                done += 1
                LOG.info("[%s/%s] OK %s displayName=%s", done, args.count, email, norm["displayName"])
            idx += 1
            time.sleep(args.sleep)
        LOG.info("完成，成功写入 %s 人（下一序号从 %s 开始）。", done, idx)
        return 0 if done >= args.count else 1

    chat_url = build_chat_completions_url(logical_base)

    sys_prompt = """你是求职数据生成器。只输出一个 JSON 数组，不要说明文字、不要 markdown 代码块。
数组中每个元素字段如下（camelCase）：
- displayName: string，中文姓名或「姓+先生/女士」
- resumeTitle: string，简历标题，如「高级 Java 开发」
- resumeSummary: string，摘要 1～3 句
- resumeFullText: string，简历正文，中文，不少于 200 字，含技能、经历、项目要点
- expectedCity: string，期望工作城市（中国城市）
- expectedIndustry: string，期望行业
- yearsExperience: string，如「应届」「1-3年」「3-5年」「5-10年」
- expectedSalaryMin: number，期望月薪下限（人民币整数元）
- expectedSalaryMax: number，期望月薪上限（人民币整数元），且 min<=max
条目之间技能栈、城市、行业应有差异。"""

    done = 0
    idx = args.start_index
    batch_no = 0

    if not args.dry_run and not probe_java(java_url):
        LOG.error("Java 不可达，中止")
        return 1

    while done < args.count:
        need = args.count - done
        n = min(args.batch, need)
        batch_no += 1
        user_prompt = (
            f"请生成 {n} 位不同的中文互联网/传统行业求职者档案，字段完整、内容互不重复。"
        )
        if args.dry_run:
            LOG.info("[dry-run] 将请求模型一批，不写入数据库")
            n = min(2, n)
            if not api_key:
                one = sample_profile_for_index(args.start_index)
                sample_json = json.dumps(
                    [one, sample_profile_for_index(args.start_index + 1)],
                    ensure_ascii=False,
                    indent=2,
                )
                LOG.info("[dry-run] 未配置 OPENAI_API_KEY，内置示例:\n%s", sample_json)
                return 0

        try:
            r = sess.post(
                chat_url,
                headers={
                    "Authorization": f"Bearer {api_key}",
                    "Content-Type": "application/json",
                },
                json={
                    "model": model,
                    "messages": [
                        {"role": "system", "content": sys_prompt},
                        {"role": "user", "content": user_prompt},
                    ],
                    "temperature": 0.85,
                },
                timeout=args.timeout,
            )
            r.raise_for_status()
            raw = r.json()["choices"][0]["message"]["content"]
            arr = extract_json_array(raw)
        except Exception as e:
            LOG.error("[batch %s] 模型失败: %s", batch_no, e)
            return 1

        if args.dry_run:
            LOG.info("[dry-run] 模型输出样例:\n%s", json.dumps(arr[:2], ensure_ascii=False, indent=2))
            LOG.info("[dry-run] 结束")
            return 0

        got = 0
        for item in arr:
            if done >= args.count:
                break
            if not isinstance(item, dict):
                continue
            email = f"seed-cand-{idx:05d}@jobs.local"
            try:
                norm = normalize_profile(item)
            except ValueError as e:
                LOG.warning("跳过 %s: %s", email, e)
                idx += 1
                continue

            token = register_or_login(sess, java_url, email, password, norm["displayName"])
            if not token:
                idx += 1
                continue
            ok = put_resume_profile(
                sess,
                java_url,
                token,
                norm["resume"],
                norm["profile"],
            )
            if ok:
                done += 1
                got += 1
                LOG.info("[%s/%s] OK %s displayName=%s", done, args.count, email, norm["displayName"])
            idx += 1
            time.sleep(args.sleep)

        if got == 0:
            LOG.error("[batch %s] 本批无人成功写入，中止。", batch_no)
            break
        if len(arr) < n:
            LOG.warning("[batch %s] 模型返回条数 %s < 请求 %s，已继续", batch_no, len(arr), n)

    LOG.info("完成，成功写入 %s 人（下一序号从 %s 开始）。", done, idx)
    return 0 if done >= args.count else 1


if __name__ == "__main__":
    raise SystemExit(main())
