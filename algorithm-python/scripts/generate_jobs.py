#!/usr/bin/env python3
"""
一次性数据生成器：调用大模型生成职位 JSON，再 POST 到 Java 写入数据库。

用法见文件末尾；支持自动探测 OPENAI_API_BASE、--clear 清空种子职位。
"""

from __future__ import annotations

import argparse
import json
import os
import random
import re
import sys
import threading
import time
from concurrent.futures import ThreadPoolExecutor, as_completed
from pathlib import Path

import requests
from dotenv import load_dotenv

ROOT = Path(__file__).resolve().parents[1]
load_dotenv(ROOT / ".env")

# 与 backend JobSeedItem 一致：title, description, location, jobType, salaryMin, salaryMax, industry


def build_chat_completions_url(base: str) -> str:
    """将 .env 中的 OPENAI_API_BASE 规范为 .../chat/completions 完整 URL。"""
    b = (base or "").strip().rstrip("/")
    if not b:
        b = "https://api.openai.com/v1"
    if b.endswith("/chat/completions"):
        return b
    if b.endswith("/v1"):
        return f"{b}/chat/completions"
    return f"{b}/v1/chat/completions"


def full_chat_url_for_candidate(cand: str) -> str:
    c = cand.strip()
    if c.endswith("/chat/completions"):
        return c
    return build_chat_completions_url(c)


def probe_working_base(api_key: str, model: str) -> str:
    """
    依次尝试几种 BASE，返回第一个能建立 HTTP 并得到服务端响应的「逻辑 BASE」（写入 .env）。
    """
    candidates = [
        "https://api.deerapi.com",
        "https://api.deerapi.com/v1",
        "https://api.deerapi.com/v1/chat/completions",
    ]
    session = requests.Session()
    session.trust_env = False
    headers = {
        "Authorization": f"Bearer {api_key}",
        "Content-Type": "application/json",
    }
    body = {
        "model": model,
        "messages": [{"role": "user", "content": "ping"}],
        "max_tokens": 5,
    }
    last_err = None
    for cand in candidates:
        url = full_chat_url_for_candidate(cand)
        try:
            r = session.post(url, headers=headers, json=body, timeout=45)
            if r.status_code < 600:
                print(f"[probe] 可用: 逻辑={cand!r} URL={url!r} HTTP {r.status_code}", file=sys.stderr)
                if cand.strip().rstrip("/").endswith("/chat/completions"):
                    return "https://api.deerapi.com/v1"
                return cand.strip().rstrip("/")
        except requests.RequestException as e:
            last_err = e
            print(f"[probe] 失败 {cand}: {e}", file=sys.stderr)
            continue
    if last_err:
        raise RuntimeError(f"三种 BASE 均无法连接: {last_err}") from last_err
    raise RuntimeError("probe 未找到可用 BASE")


def persist_openai_base_to_env(logical_base: str) -> None:
    """将探测成功的逻辑 BASE 写回 algorithm-python/.env（仅改 OPENAI_API_BASE 行）。"""
    env_path = ROOT / ".env"
    if not env_path.is_file():
        return
    text = env_path.read_text(encoding="utf-8", errors="replace")
    lines = text.splitlines(keepends=True)
    out = []
    found = False
    for line in lines:
        if line.strip().startswith("OPENAI_API_BASE="):
            out.append(f"OPENAI_API_BASE={logical_base}\n")
            found = True
        else:
            out.append(line)
    if not found:
        out.append(f"\nOPENAI_API_BASE={logical_base}\n")
    env_path.write_text("".join(out), encoding="utf-8")


def extract_json_array(text: str) -> list:
    text = text.strip()
    m = re.search(r"```(?:json)?\s*([\s\S]*?)```", text)
    if m:
        text = m.group(1).strip()
    arr = json.loads(text)
    if not isinstance(arr, list):
        raise ValueError("模型返回不是 JSON 数组")
    return arr


def _salary_int(v) -> int | None:
    if v is None or v == "":
        return None
    return int(float(v))


def normalize_job(obj: dict) -> dict:
    """输出字段名与 Java JobSeedItem + Jackson camelCase 一致。"""
    title = (obj.get("title") or "").strip()
    if not title:
        raise ValueError("缺少 title")
    smin = obj.get("salary_min") or obj.get("salaryMin")
    smax = obj.get("salary_max") or obj.get("salaryMax")
    a = _salary_int(smin)
    b = _salary_int(smax)
    if a is not None and b is not None and a > b:
        a, b = b, a
    jt = (obj.get("job_type") or obj.get("jobType") or "FULL_TIME").strip()
    if jt not in ("FULL_TIME", "PART_TIME", "INTERN", "CONTRACT"):
        jt = "FULL_TIME"
    ind = (obj.get("industry") or "")[:128]
    ic = (obj.get("industry_category") or obj.get("industryCategory") or "").strip()
    if not ic and ind:
        ic = ind.split("/", 1)[0].strip() if "/" in ind else ind
    if not ic:
        ic = "其他"

    click = obj.get("click_count") or obj.get("clickCount")
    click_val = int(click) if click is not None else random.randint(0, 9999)

    return {
        "title": title[:512],
        "description": (obj.get("description") or "")[:8000],
        "location": (obj.get("location") or "全国")[:256],
        "jobType": jt[:64],
        "salaryMin": a,
        "salaryMax": b,
        "industry": ind,
        "industryCategory": ic[:128],
        "clickCount": click_val,
    }


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--total", type=int, default=5000, help="总生成条数")
    ap.add_argument("--batch", type=int, default=25, help="每批调用模型生成的条数（≤200）")
    ap.add_argument("--sleep", type=float, default=0.1, help="每批成功入库后休眠秒数（多线程时可减小）")
    ap.add_argument(
        "--workers",
        type=int,
        default=4,
        help="并行线程数（每线程独立 HTTP 会话，同时请求大模型与入库）",
    )
    ap.add_argument(
        "--timeout",
        type=int,
        default=300,
        help="单次大模型请求超时秒数（deepseek-r1 等推理模型建议 ≥300）",
    )
    ap.add_argument(
        "--clear",
        action="store_true",
        help="生成前删除种子企业下全部职位",
    )
    ap.add_argument(
        "--no-probe",
        action="store_true",
        help="跳过 BASE 探测，直接使用 .env 中的 OPENAI_API_BASE",
    )
    args = ap.parse_args()

    if args.batch < 1 or args.batch > 200:
        print("--batch 应在 1..200", file=sys.stderr)
        return 1
    if args.workers < 1 or args.workers > 32:
        print("--workers 应在 1..32", file=sys.stderr)
        return 1

    api_key = os.getenv("OPENAI_API_KEY", "").strip()
    model = os.getenv("MODEL_NAME") or os.getenv("OPENAI_MODEL") or "deepseek-r1"
    java_url = os.getenv("JAVA_BACKEND_URL", "http://localhost:8080").strip()
    seed_key = os.getenv("APP_SECURITY_API_KEY") or os.getenv("JAVA_API_KEY") or "dev-seed-key-change-me"

    if not api_key:
        print("请在 .env 中配置 OPENAI_API_KEY", file=sys.stderr)
        return 1

    logical_base = (os.getenv("OPENAI_API_BASE") or os.getenv("OPENAI_BASE_URL") or "").strip()
    if not args.no_probe:
        try:
            logical_base = probe_working_base(api_key, model)
            persist_openai_base_to_env(logical_base)
            print(f"已写入 .env OPENAI_API_BASE={logical_base}", file=sys.stderr)
        except Exception as e:
            print(f"探测失败，使用 .env 原值: {e}", file=sys.stderr)
            if not logical_base:
                logical_base = "https://api.openai.com/v1"
    else:
        if not logical_base:
            logical_base = "https://api.openai.com/v1"

    main_session = requests.Session()
    main_session.trust_env = False

    def chat_fn(session: requests.Session, messages: list[dict]) -> str:
        url = build_chat_completions_url(logical_base)
        r = session.post(
            url,
            headers={
                "Authorization": f"Bearer {api_key}",
                "Content-Type": "application/json",
            },
            json={"model": model, "messages": messages, "temperature": 0.75},
            timeout=args.timeout,
        )
        r.raise_for_status()
        return r.json()["choices"][0]["message"]["content"]

    if args.clear:
        try:
            url = java_url.rstrip("/") + "/api/seed/jobs"
            r = main_session.delete(url, headers={"X-API-Key": seed_key}, timeout=60)
            r.raise_for_status()
            n = int(r.json().get("deleted", 0))
            print(f"已清空种子职位: {n} 条", file=sys.stderr)
        except requests.RequestException as e:
            print(f"清空失败（可忽略，若无种子数据）: {e}", file=sys.stderr)

    industries = [
        "互联网/软件",
        "金融/银行/保险",
        "制造业",
        "零售/电商",
        "医疗健康",
        "教育培训",
        "房地产/建筑",
        "物流供应链",
        "能源/化工",
        "文化传媒",
        "政府/非营利",
    ]

    sys_prompt = """你是招聘数据生成器。只输出一个 JSON 数组，不要任何说明、不要 markdown 代码块。
数组中每个元素为对象，字段必须严格如下（与 Java 后端入库一致）：
- title: string，必填，职位标题，不超过 512 字
- description: string，职位描述，中文，80～400 字
- location: string，中国城市名
- job_type: string，仅允许 FULL_TIME、PART_TIME、INTERN、CONTRACT 之一
- salary_min: number，人民币月薪下限（整数元）
- salary_max: number，人民币月薪上限（整数元），且 salary_min <= salary_max
- industry: string，行业细类标签，不超过 128 字（可与批次主题一致或为其子类）
- industry_category: string，行业大类，不超过 128 字（如「互联网」「金融」）"""

    batches: list[tuple[int, int, str]] = []
    left = args.total
    bi = 0
    while left > 0:
        n = min(args.batch, left)
        batches.append((bi + 1, n, industries[bi % len(industries)]))
        left -= n
        bi += 1

    progress_lock = threading.Lock()
    done_so_far = 0

    def run_one(task: tuple[int, int, str]) -> int:
        nonlocal done_so_far
        batch_num, n, ind = task
        sess = requests.Session()
        sess.trust_env = False
        user_prompt = (
            f"请生成 {n} 条与「{ind}」相关的不同职位，标题互不重复，"
            f"industry 与「{ind}」一致或为其子类。"
        )
        last_err: Exception | None = None
        arr = None
        for attempt in range(1, 6):
            try:
                raw = chat_fn(
                    sess,
                    [{"role": "system", "content": sys_prompt}, {"role": "user", "content": user_prompt}],
                )
                arr = extract_json_array(raw)
                last_err = None
                break
            except Exception as e:
                last_err = e
                print(f"[#{batch_num}] 模型调用失败 (第{attempt}/5): {e}", file=sys.stderr, flush=True)
                if attempt < 5:
                    time.sleep(min(8.0, 1.5 * attempt))
        if last_err is not None or arr is None:
            return 0

        normalized = []
        for item in arr[:n]:
            if not isinstance(item, dict):
                continue
            try:
                normalized.append(normalize_job(item))
            except ValueError:
                continue
        if len(normalized) < max(1, n // 2):
            print(f"[#{batch_num}] 本批有效职位过少（{len(normalized)}/{n}），跳过", file=sys.stderr, flush=True)
            return 0

        try:
            url = java_url.rstrip("/") + "/api/seed/jobs"
            r = sess.post(
                url,
                headers={"X-API-Key": seed_key, "Content-Type": "application/json"},
                json={"jobs": normalized},
                timeout=120,
            )
            r.raise_for_status()
            out = r.json()
            saved = int(out.get("saved", len(normalized)))
            with progress_lock:
                done_so_far += saved
                cur = done_so_far
            print(f"[{cur}/{args.total}] 本批写入 {saved} 条 (batch #{batch_num}, worker)", flush=True)
            time.sleep(args.sleep)
            return saved
        except requests.HTTPError as e:
            print(
                f"[#{batch_num}] Java 入库失败: {e.response.status_code} {e.response.text}",
                file=sys.stderr,
                flush=True,
            )
            return 0
        except Exception as e:
            print(f"[#{batch_num}] 入库异常: {e}", file=sys.stderr, flush=True)
            return 0

    print(
        f"共 {len(batches)} 批，{args.workers} 线程并行，模型={model!r}，超时={args.timeout}s",
        file=sys.stderr,
        flush=True,
    )
    total_saved = 0
    with ThreadPoolExecutor(max_workers=args.workers) as ex:
        futures = [ex.submit(run_one, b) for b in batches]
        for fut in as_completed(futures):
            try:
                total_saved += fut.result()
            except Exception as e:
                print(f"任务异常: {e}", file=sys.stderr, flush=True)

    if total_saved < args.total:
        print(
            f"警告: 共写入 {total_saved} 条，目标 {args.total}。可检查日志后重跑不足部分。",
            file=sys.stderr,
            flush=True,
        )
    print("完成。", flush=True)
    return 0 if total_saved >= args.total else 1


if __name__ == "__main__":
    raise SystemExit(main())
