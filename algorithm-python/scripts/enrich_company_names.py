#!/usr/bin/env python3
"""
为「种子批量企业」下的职位生成差异化 company_display_name，直接写回 PostgreSQL jobs 表。
需先执行后端 Flyway V4（jobs.company_display_name 列），且 Java 使用 localpg。

依据：岗位标题、地点、job_type、industry 生成中文公司名（2～24 字），避免千篇一律。
"""

from __future__ import annotations

import argparse
import json
import os
import re
import sys
import time
from pathlib import Path

import requests
from dotenv import load_dotenv

ROOT = Path(__file__).resolve().parents[1]
load_dotenv(ROOT / ".env")

try:
    import psycopg2
    from psycopg2.extras import execute_batch
except ImportError:
    print("请安装: pip install psycopg2-binary", file=sys.stderr)
    raise SystemExit(1)

SEED_EMAIL = "seed-bulk@jobs.local"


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
    text = text.strip()
    m = re.search(r"```(?:json)?\s*([\s\S]*?)```", text)
    if m:
        text = m.group(1).strip()
    arr = json.loads(text)
    if not isinstance(arr, list):
        raise ValueError("模型返回不是 JSON 数组")
    return arr


def chat_completion(
    session: requests.Session,
    logical_base: str,
    api_key: str,
    model: str,
    messages: list[dict],
    timeout: int,
) -> str:
    url = build_chat_completions_url(logical_base)
    r = session.post(
        url,
        headers={"Authorization": f"Bearer {api_key}", "Content-Type": "application/json"},
        json={"model": model, "messages": messages, "temperature": 0.85},
        timeout=timeout,
    )
    r.raise_for_status()
    return r.json()["choices"][0]["message"]["content"]


def connect_pg():
    host = os.getenv("PG_HOST", os.getenv("POSTGRES_HOST", "localhost"))
    port = int(os.getenv("PG_PORT", os.getenv("POSTGRES_PORT", "5432")))
    db = os.getenv("PG_DATABASE", os.getenv("POSTGRES_DB", "jobdb"))
    user = os.getenv("PG_USER", os.getenv("POSTGRES_USER", "job"))
    password = os.getenv("PG_PASSWORD", os.getenv("POSTGRES_PASSWORD", "job"))
    return psycopg2.connect(host=host, port=port, dbname=db, user=user, password=password)


def ensure_column(conn) -> None:
    with conn.cursor() as cur:
        cur.execute(
            """
            SELECT 1 FROM information_schema.columns
            WHERE table_schema = 'public' AND table_name = 'jobs'
              AND column_name = 'company_display_name'
            """
        )
        if cur.fetchone() is None:
            raise RuntimeError(
                "数据库缺少 jobs.company_display_name 列。请先启动 backend-java（localpg）"
                " 以执行 Flyway V4，或手动执行 migration V4 SQL。"
            )


def fetch_pending(conn, limit: int | None):
    sql = """
        SELECT j.id, j.title, j.location, j.job_type, j.industry
        FROM jobs j
        INNER JOIN companies c ON j.company_id = c.id
        INNER JOIN users u ON c.owner_user_id = u.id
        WHERE u.email = %s
          AND (j.company_display_name IS NULL OR trim(j.company_display_name) = '')
        ORDER BY j.id
    """
    if limit is not None:
        sql += " LIMIT %s"
    with conn.cursor() as cur:
        if limit is not None:
            cur.execute(sql, (SEED_EMAIL, limit))
        else:
            cur.execute(sql, (SEED_EMAIL,))
        return [
            {
                "id": r[0],
                "title": r[1] or "",
                "location": r[2] or "",
                "job_type": r[3] or "",
                "industry": r[4] or "",
            }
            for r in cur.fetchall()
        ]


def build_prompt(batch: list[dict]) -> str:
    lines = []
    for row in batch:
        lines.append(
            {
                "job_id": row["id"],
                "title": row["title"][:200],
                "location": row["location"][:64],
                "job_type": row["job_type"][:32],
                "industry": row["industry"][:128],
            }
        )
    return json.dumps(lines, ensure_ascii=False)


def normalize_name(s: str) -> str:
    s = (s or "").strip()
    s = re.sub(r"\s+", "", s)
    if len(s) > 64:
        s = s[:64]
    return s


def apply_updates(conn, pairs: list[tuple[int, str]]):
    with conn.cursor() as cur:
        execute_batch(
            cur,
            "UPDATE jobs SET company_display_name = %s WHERE id = %s",
            [(name, jid) for jid, name in pairs],
            page_size=100,
        )
    conn.commit()


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--batch-size", type=int, default=12, help="每批调用模型处理的职位数")
    ap.add_argument(
        "--model",
        default=os.getenv("ENRICH_MODEL_NAME")
        or os.getenv("MODEL_NAME")
        or "gpt-4o-mini",
        help="用于起名的模型（可用便宜小模型，默认 ENRICH_MODEL_NAME 或 MODEL_NAME）",
    )
    ap.add_argument("--timeout", type=int, default=120, help="单次请求超时秒数")
    ap.add_argument("--limit", type=int, default=None, help="仅处理前 N 条（调试）")
    ap.add_argument("--dry-run", action="store_true", help="只打印不更新数据库")
    args = ap.parse_args()

    api_key = os.getenv("OPENAI_API_KEY", "").strip()
    logical_base = (os.getenv("OPENAI_API_BASE") or os.getenv("OPENAI_BASE_URL") or "").strip()
    if not logical_base:
        logical_base = "https://api.openai.com/v1"
    if not api_key:
        print("请在 .env 中配置 OPENAI_API_KEY", file=sys.stderr)
        return 1

    session = requests.Session()
    session.trust_env = False

    sys_msg = """你是中文招聘数据助手。用户会给出 JSON 数组，每项含 job_id、title、location、job_type、industry。
请为每条职位生成一个**虚构但合理的中文公司或雇主名称**（2～24 个字），需与地点、行业、岗位类型相符，名称不要重复、不要用「多行业职位库」等占位词。
只输出一个 JSON 数组，不要 markdown、不要解释。数组元素格式严格为：
{"job_id": <整数>, "company_name": "<字符串>"}
必须覆盖输入中的每一个 job_id，且 job_id 与输入一致。"""

    conn = connect_pg()
    try:
        ensure_column(conn)
        rows = fetch_pending(conn, args.limit)
    except Exception as e:
        print(f"数据库错误: {e}", file=sys.stderr)
        return 1

    if not rows:
        print("没有待处理的种子职位（或已全部有 company_display_name）。")
        return 0

    total = len(rows)
    print(f"待处理 {total} 条，batch_size={args.batch_size}，model={args.model!r}", flush=True)

    done = 0
    i = 0
    while i < len(rows):
        chunk = rows[i : i + args.batch_size]
        i += len(chunk)
        user_content = "请为下列职位生成公司名：\n" + build_prompt(chunk)
        last_err = None
        raw = None
        arr = None
        for attempt in range(1, 6):
            try:
                raw = chat_completion(
                    session,
                    logical_base,
                    api_key,
                    args.model,
                    [{"role": "system", "content": sys_msg}, {"role": "user", "content": user_content}],
                    args.timeout,
                )
                arr = extract_json_array(raw)
                last_err = None
                break
            except Exception as e:
                last_err = e
                print(f"模型失败 (第{attempt}/5): {e}", file=sys.stderr, flush=True)
                time.sleep(min(6.0, 1.2 * attempt))

        if last_err is not None or raw is None or arr is None:
            print(f"批次放弃（job_id {chunk[0]['id']} 起）: {last_err}", file=sys.stderr)
            continue

        id_to_name: dict[int, str] = {}
        for item in arr:
            if not isinstance(item, dict):
                continue
            jid = item.get("job_id") or item.get("jobId")
            name = item.get("company_name") or item.get("companyName")
            if jid is None or name is None:
                continue
            try:
                jid = int(jid)
            except (TypeError, ValueError):
                continue
            id_to_name[jid] = normalize_name(str(name))

        expected = {r["id"] for r in chunk}
        pairs: list[tuple[int, str]] = []
        for r in chunk:
            jid = r["id"]
            name = id_to_name.get(jid)
            if not name:
                # 兜底：地点 + 行业简写
                loc = (r["location"] or "本地")[:4]
                ind = (r["industry"] or "企业")[:8]
                name = normalize_name(f"{loc}{ind}工作室")
            pairs.append((jid, name))

        if args.dry_run:
            print(f"[dry-run] 本批 {len(pairs)} 条，示例: {pairs[:2]}", flush=True)
        else:
            apply_updates(conn, pairs)
        done += len(pairs)
        print(f"[{done}/{total}] 已写入本批 {len(pairs)} 条", flush=True)
        time.sleep(0.15)

    print("完成。", flush=True)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
