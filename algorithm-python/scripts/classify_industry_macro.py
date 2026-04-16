#!/usr/bin/env python3
"""
将 jobs 表中的「具体行业/小类」映射为统一的「行业大类」industry_macro。
只更新 industry_macro，不修改 industry、industry_category（小类）。

默认：全表重跑 industry_macro。
  --only-null：仅 NULL；--retry-missed：补跑 NULL/空/旧「其他」；
  --redo-other：仅重跑当前 industry_macro =「其他」的行（配合强制非「其他」归类）。

并行：默认 20 线程同时调用 Chat Completions（可通过环境变量 MACRO_CLASSIFY_WORKERS 调整）。

用法（在 algorithm-python 目录）:
  set OPENAI_API_KEY=...
  python scripts/classify_industry_macro.py              # 全表重跑
  python scripts/classify_industry_macro.py --retry-missed   # 补跑：空/旧「其他」
  python scripts/classify_industry_macro.py --redo-other       # 仅把「其他」重分到具体大类

可选:
  set DATABASE_URL=postgresql://job:job@localhost:5432/jobdb
  set MACRO_CLASSIFY_WORKERS=20
"""

from __future__ import annotations

import argparse
import json
import os
import re
import sys
import threading
import time
from concurrent.futures import ThreadPoolExecutor, as_completed
from pathlib import Path

import psycopg2
import requests
from dotenv import load_dotenv

ROOT = Path(__file__).resolve().parents[1]
load_dotenv(ROOT / ".env")

# 固定 19 个大类（不含「其他」：脚本与兜底均必须落到具体类）
MACRO_CATEGORIES: tuple[str, ...] = (
    "IT/互联网",
    "金融",
    "制造业",
    "教育培训",
    "医疗健康",
    "零售/电商",
    "房地产/建筑",
    "文化传媒",
    "物流运输",
    "能源/环保",
    "农林牧渔",
    "餐饮酒店旅游",
    "专业服务",
    "政府/公共事业",
    "汽车/交通出行",
    "法律服务",
    "文娱体育",
    "人力资源服务",
    "安全/安保",
)

# 模型偶发简写 → 白名单全称
MACRO_ALIASES: dict[str, str] = {
    "互联网": "IT/互联网",
    "IT": "IT/互联网",
    "IT互联网": "IT/互联网",
    "其它": "专业服务",
}

# 关键词与模型均无法判定时仍须落一类（泛商务/杂项）
DEFAULT_MACRO_FALLBACK: str = "专业服务"

# 关键词兜底：当模型返回不在白名单时，按小类文本归并（不覆盖小类字段）
KEYWORD_MACRO_HINTS: list[tuple[str, str]] = [
    (
        "教育培训",
        "教育|培训|学校|大学|学院|留学|留学服务|K12|幼教|早教|职教|职业教育|在线教育|教育科技|教辅|教培|考研|公考|语言培训|素质教育|教务|托育|课外",
    ),
    ("IT/互联网", "IT|互联网|软件|开发|运维|云计算|大数据|人工智能|算法|网络安全|电商技术|WEB|前端|后端|程序员"),
    ("金融", "银行|证券|保险|基金|信托|期货|支付|金融科技|风控|信贷|理财|投行"),
    ("医疗健康", "医院|医药|医疗|生物|制药|器械|健康|康复|医美|护理|诊所"),
    ("制造业", "制造|工厂|机械|电子|半导体|汽车|零部件|重工|自动化设备|注塑|模具"),
    ("文化传媒", "媒体|广告|出版|影视|短视频|直播|内容|公关|品牌策划"),
    ("房地产/建筑", "房地产|建筑|物业|装修|工程|建材|景观|施工|造价"),
    ("物流运输", "物流|快递|供应链|仓储|货运|港口|航运|冷链"),
    ("零售/电商", "零售|超市|百货|电商|新零售|快消|连锁|导购"),
    ("餐饮酒店旅游", "餐饮|酒店|旅游|景区|旅行社|民宿|外卖"),
    ("能源/环保", "能源|电力|石油|化工|新能源|光伏|风电|环保|水务|双碳"),
    ("农林牧渔", "农业|林业|畜牧|渔业|种植|养殖|农资"),
    ("汽车/交通出行", "汽车|出行|网约车|共享单车|轨道交通|航空|铁路"),
    (
        "专业服务",
        "咨询|审计|会计|税务|调研|设计|猎头外包|翻译|科研|研究院|实验室|检验检测|技术服务",
    ),
    ("人力资源服务", "人力|招聘|外包|劳务派遣|HRSaaS"),
    ("法律服务", "律师|律所|法务"),
    ("文娱体育", "游戏|体育|健身|赛事|娱乐|动漫"),
    ("安全/安保", "安防|安保|消防|保安"),
    ("政府/公共事业", "政府|事业单位|公共|非营利|NGO"),
]

MACRO_SET = set(MACRO_CATEGORIES)


def chat_url() -> str:
    base = (os.environ.get("OPENAI_API_BASE") or "https://api.openai.com/v1").strip().rstrip("/")
    if base.endswith("/chat/completions"):
        return base
    return f"{base}/chat/completions"


def build_system_prompt() -> str:
    cats = "\n".join(f"- {c}" for c in MACRO_CATEGORIES)
    return f"""你是中文招聘行业的「行业大类」归类专家。用户会提供某职位的两个小类字段（仅作参考，不要改写）：
- industry：岗位上的细分行业描述
- industry_category：行业类目/标签

你的任务：只输出一个「行业大类」名称，必须从下面 **固定列表中恰好选一项**（字面值完全一致，不要增删字）：

{cats}

**合并规则（重要）**：
- 凡与学校、培训、留学、K12、职业教育、教育科技、在线教育、早幼教、教培、教辅、考研公考等相关的，一律归为 **教育培训**。
- 凡 IT 咨询、IT 服务、IT 运维、WEB 开发、软件开发、互联网运营等，一律归为 **IT/互联网**。
- 凡银行、证券、保险、金融科技等，归为 **金融**。
- **禁止**输出「其他」「其它」「未知」或列表外的名称；信息少时也要根据字面**就近归入**最接近的一类（例如泛商务、未写明行业但偏职能的可归 **专业服务**；偏技术未写明的可归 **IT/互联网**）。

禁止输出列表以外的名称；禁止解释。"""


def build_user_prompt(job_id: int, industry: str | None, industry_category: str | None) -> str:
    ind = (industry or "").strip() or "（空）"
    cat = (industry_category or "").strip() or "（空）"
    return f"""job_id={job_id}
industry（小类，勿改）: {ind}
industry_category（小类，勿改）: {cat}

只回复一行 JSON：{{"macro":"大类名称"}}，macro 必须是固定列表中的一项。"""


def parse_macro_from_response(text: str) -> str | None:
    if not text or not str(text).strip():
        return None
    text = str(text).strip()
    text = re.sub(r"^```(?:json)?\s*", "", text)
    text = re.sub(r"\s*```$", "", text)
    try:
        obj = json.loads(text)
        m = obj.get("macro")
        if isinstance(m, str) and m.strip():
            s = m.strip()
            if s in ("其他", "其它", "未知", "不确定", "无"):
                return None
            return s
    except json.JSONDecodeError:
        m2 = re.search(r'"macro"\s*:\s*"([^"]+)"', text)
        if m2:
            s = m2.group(1).strip()
            if s in ("其他", "其它", "未知", "不确定", "无"):
                return None
            return s
    # 兜底：从文本中找白名单项（长名优先；禁止把「其他」当有效类）
    for c in sorted(MACRO_CATEGORIES, key=len, reverse=True):
        if c in text:
            return c
    return None


def extract_chat_content(r: requests.Response) -> str:
    """兼容 OpenAI 兼容网关：非 JSON 响应、content 为 list、空 body。"""
    raw = (r.text or "").strip()
    if not raw:
        return ""
    data = None
    try:
        data = r.json()
    except ValueError:
        m = re.search(r"\{[\s\S]*\}", raw)
        if m:
            try:
                data = json.loads(m.group(0))
            except json.JSONDecodeError:
                return raw
        else:
            return raw
    if not isinstance(data, dict):
        return raw
    err = data.get("error")
    if err is not None:
        if isinstance(err, dict):
            msg = err.get("message") or err.get("code") or json.dumps(err, ensure_ascii=False)
            raise RuntimeError(str(msg) if msg else "api error")
        raise RuntimeError(str(err))
    ch = data.get("choices")
    if not ch or not isinstance(ch, list):
        return raw
    msg = ch[0].get("message") or {}
    content = msg.get("content")
    if content is None:
        return ""
    if isinstance(content, list):
        parts: list[str] = []
        for p in content:
            if isinstance(p, dict):
                if p.get("type") == "text" and p.get("text"):
                    parts.append(str(p["text"]))
                elif "text" in p:
                    parts.append(str(p["text"]))
            elif isinstance(p, str):
                parts.append(p)
        return "".join(parts).strip()
    return str(content).strip()


def normalize_macro(raw: str | None, industry: str | None, industry_category: str | None) -> str:
    s = (raw or "").strip()
    if s in ("其他", "其它", "未知", "不确定", "无"):
        s = ""
    if s and s in MACRO_ALIASES:
        s = MACRO_ALIASES[s]
    if s and s in MACRO_SET:
        return s
    blob = f"{industry or ''} {industry_category or ''}"
    for macro, pattern in KEYWORD_MACRO_HINTS:
        if re.search(pattern, blob, re.I):
            if macro in MACRO_SET:
                return macro
    if "科研" in blob or "研究院" in blob or "检测" in blob:
        return "专业服务"
    return DEFAULT_MACRO_FALLBACK


_session_local = threading.local()


def get_session() -> requests.Session:
    if not getattr(_session_local, "s", None):
        _session_local.s = requests.Session()
        _session_local.s.trust_env = False
    return _session_local.s


def classify_one(
    job_id: int,
    industry: str | None,
    industry_category: str | None,
    api_key: str,
    model: str,
    timeout: int,
    max_retries: int,
) -> tuple[int, str]:
    headers = {"Authorization": f"Bearer {api_key}", "Content-Type": "application/json"}
    body: dict = {
        "model": model,
        "messages": [
            {"role": "system", "content": build_system_prompt()},
            {"role": "user", "content": build_user_prompt(job_id, industry, industry_category)},
        ],
        "temperature": 0.1,
        "max_tokens": 120,
    }
    if os.environ.get("MACRO_JSON_MODE", "").strip() in ("1", "true", "yes"):
        body["response_format"] = {"type": "json_object"}

    last_err: Exception | None = None
    for attempt in range(max_retries):
        try:
            r = get_session().post(chat_url(), headers=headers, json=body, timeout=timeout)
            if r.status_code == 429:
                time.sleep(min(8.0, 2 ** attempt))
                continue
            r.raise_for_status()
            text = extract_chat_content(r)
            macro = parse_macro_from_response(text)
            macro = normalize_macro(macro, industry, industry_category)
            return job_id, macro
        except Exception as e:
            last_err = e
            time.sleep(0.35 * (attempt + 1))
    print(f"[WARN] job_id={job_id} 失败，使用关键词兜底: {last_err!r}", file=sys.stderr)
    return job_id, normalize_macro(None, industry, industry_category)


def fetch_all_jobs(
    conn, *, only_null: bool, retry_missed: bool, redo_other: bool
) -> list[tuple[int, str | None, str | None]]:
    cur = conn.cursor()
    if redo_other:
        cur.execute(
            """
            SELECT id, industry, industry_category FROM jobs
            WHERE industry_macro = '其他'
            ORDER BY id
            """
        )
    elif retry_missed:
        # 初次跑漏、旧脚本写入的「其他」、或仍为空的行
        cur.execute(
            """
            SELECT id, industry, industry_category FROM jobs
            WHERE industry_macro IS NULL
               OR TRIM(industry_macro) = ''
               OR industry_macro = '其他'
            ORDER BY id
            """
        )
    elif only_null:
        cur.execute(
            "SELECT id, industry, industry_category FROM jobs WHERE industry_macro IS NULL ORDER BY id"
        )
    else:
        cur.execute("SELECT id, industry, industry_category FROM jobs ORDER BY id")
    rows = cur.fetchall()
    cur.close()
    return rows


def main() -> int:
    ap = argparse.ArgumentParser(description="归类 jobs.industry_macro（不改小类）")
    g = ap.add_mutually_exclusive_group()
    g.add_argument(
        "--only-null",
        action="store_true",
        help="仅 industry_macro 为 NULL 的行",
    )
    g.add_argument(
        "--retry-missed",
        action="store_true",
        help="补跑：NULL、空字符串、或旧值「其他」",
    )
    g.add_argument(
        "--redo-other",
        action="store_true",
        help="仅重跑 industry_macro 当前为「其他」的行（强制归入 19 类之一）",
    )
    ap.add_argument("--limit", type=int, default=0, help="仅处理前 N 条（调试）")
    args = ap.parse_args()

    only_null = args.only_null
    retry_missed = args.retry_missed
    redo_other = args.redo_other
    limit_n = args.limit
    db_url = os.environ.get("DATABASE_URL", "postgresql://job:job@localhost:5432/jobdb")
    api_key = os.environ.get("OPENAI_API_KEY", "").strip()
    model = os.environ.get("OPENAI_MODEL") or os.environ.get("MODEL_NAME") or "gpt-4o-mini"
    model = str(model).strip()
    workers = int(os.environ.get("MACRO_CLASSIFY_WORKERS", "20"))
    workers = max(1, min(workers, 32))
    timeout = int(os.environ.get("MACRO_CLASSIFY_TIMEOUT", "90"))
    retries = int(os.environ.get("MACRO_CLASSIFY_RETRIES", "3"))

    if not api_key:
        print("OPENAI_API_KEY 未设置", file=sys.stderr)
        return 1

    conn = psycopg2.connect(db_url)
    rows = fetch_all_jobs(
        conn, only_null=only_null, retry_missed=retry_missed, redo_other=redo_other
    )
    conn.close()
    if limit_n and limit_n > 0:
        rows = rows[:limit_n]
    n = len(rows)
    if redo_other:
        mode = "仅重跑「其他」→ 强制 19 类"
    elif retry_missed:
        mode = "补跑（NULL/空/「其他」）"
    elif only_null:
        mode = "仅 industry_macro 为 NULL"
    else:
        mode = "全表重跑 industry_macro"
    print(f"模式: {mode} | 待处理: {n} 条 | 线程: {workers}", file=sys.stderr)
    if n == 0:
        print("无数据，退出", file=sys.stderr)
        return 0

    results: list[tuple[str, int]] = []
    done = 0
    lock = threading.Lock()

    def task(row: tuple) -> None:
        nonlocal done
        jid, ind, icat = row
        _, macro = classify_one(jid, ind, icat, api_key, model, timeout, retries)
        with lock:
            results.append((macro, jid))
            done += 1
            if done % 50 == 0 or done == n:
                print(f"进度 {done}/{n}", file=sys.stderr)

    with ThreadPoolExecutor(max_workers=workers) as ex:
        list(ex.map(task, rows))

    conn = psycopg2.connect(db_url)
    conn.autocommit = False
    cur = conn.cursor()
    cur.executemany("UPDATE jobs SET industry_macro = %s WHERE id = %s", results)
    conn.commit()
    cur.close()
    conn.close()
    print(f"完成，已写入 {len(results)} 条 industry_macro", file=sys.stderr)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
