#!/usr/bin/env python3
"""
将职位文本嵌入后写入 jobs.embedding_vector（JSON），供后续「预计算向量 + 简历相似度」演进。

文本拼接规则与 Java RecommendationService 一致：description 前加 [行业:…]（若有 industry）。

用法（在 algorithm-python 目录）:
  set DATABASE_URL=postgresql://...
  python scripts/backfill_job_embeddings.py
  python scripts/backfill_job_embeddings.py --only-published --limit 100
  python scripts/backfill_job_embeddings.py --dry-run
"""

from __future__ import annotations

import argparse
import json
import os
import sys
from pathlib import Path

import psycopg2
from dotenv import load_dotenv

ROOT = Path(__file__).resolve().parents[1]
load_dotenv(ROOT / ".env")
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from embedding_config import embedding_model_name, load_sentence_transformer


def build_job_text(title: str | None, industry: str | None, description: str | None) -> str:
    t = (title or "").strip()
    desc = (description or "").strip()
    ind = (industry or "").strip()
    if ind:
        desc = f"[行业:{ind}]\n{desc}"
    block = f"{t}\n{desc}".strip()
    return block if block else t


def main() -> int:
    ap = argparse.ArgumentParser(description="回填 jobs.embedding_vector（SentenceTransformer）")
    ap.add_argument(
        "--all-status",
        action="store_true",
        help="包含非已发布职位（默认仅 PUBLISHED）",
    )
    ap.add_argument("--limit", type=int, default=0, help="最多处理 N 条（0 表示不限制）")
    ap.add_argument("--batch-size", type=int, default=32, help="encode 批大小")
    ap.add_argument("--dry-run", action="store_true", help="只打印条数不写库")
    args = ap.parse_args()

    db_url = os.environ.get("DATABASE_URL", "postgresql://job:job@localhost:5432/jobdb")
    model_name = embedding_model_name()

    only_pub = not args.all_status

    conn = psycopg2.connect(db_url)
    cur = conn.cursor()
    where = "WHERE 1=1"
    if only_pub:
        where += " AND status = 'PUBLISHED'"
    sql = f"SELECT id, title, industry, description FROM jobs {where} ORDER BY id"
    cur.execute(sql)
    rows = cur.fetchall()
    cur.close()
    if args.limit and args.limit > 0:
        rows = rows[: args.limit]

    n = len(rows)
    print(f"待处理: {n} 条 | 模型: {model_name} | dry_run={args.dry_run}", file=sys.stderr)
    if n == 0:
        conn.close()
        return 0

    if args.dry_run:
        conn.close()
        return 0

    model = load_sentence_transformer()

    updated = 0
    bs = max(1, args.batch_size)
    for i in range(0, n, bs):
        chunk = rows[i : i + bs]
        texts = [build_job_text(t, ind, d) for (_id, t, ind, d) in chunk]
        vectors = model.encode(texts)
        cur = conn.cursor()
        for j, row in enumerate(chunk):
            jid, _t, _ind, _d = row
            vec = vectors[j]
            payload = {
                "model": model_name,
                "dim": int(len(vec)),
                "embedding": [float(x) for x in vec.tolist()],
            }
            cur.execute(
                "UPDATE jobs SET embedding_vector = %s WHERE id = %s",
                (json.dumps(payload, ensure_ascii=False), jid),
            )
            updated += 1
        conn.commit()
        cur.close()
        print(f"进度 {min(i + bs, n)}/{n}", file=sys.stderr)

    conn.close()
    print(f"完成，已更新 {updated} 条 embedding_vector", file=sys.stderr)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
