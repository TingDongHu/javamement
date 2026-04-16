#!/usr/bin/env python3
"""
单独验证 algorithm-python HTTP 层是否能正常回答（不经过 Java / 前端）。

用法（二选一）：
1) 先启动算法服务：在项目根目录执行  python app.py
   再执行：           python scripts/verify_algo_layer.py
2) 本脚本可等待服务就绪（默认最多 180 秒）：
   python scripts/verify_algo_layer.py --wait-ready 180

可选：仅测上游 LLM 连通（不经 Flask）：
   python scripts/verify_algo_layer.py --direct-upstream
"""
from __future__ import annotations

import argparse
import os
import sys
import time
from pathlib import Path

import requests

_ROOT = Path(__file__).resolve().parent.parent
if str(_ROOT) not in sys.path:
    sys.path.insert(0, str(_ROOT))


def _load_dotenv() -> None:
    try:
        from dotenv import load_dotenv

        load_dotenv(_ROOT / ".env")
    except ImportError:
        pass


def _service_key() -> str:
    return (
        os.getenv("SERVICE_API_KEY", "").strip()
        or os.getenv("APP_SECURITY_API_KEY", "").strip()
    )


def verify_direct_upstream() -> int:
    _load_dotenv()
    key = os.getenv("OPENAI_API_KEY", "").strip()
    base = os.getenv("OPENAI_API_BASE", "https://api.openai.com/v1").strip().rstrip("/")
    model = os.getenv("MODEL_NAME", "gpt-4o-mini").strip()
    if not key:
        print("FAIL: OPENAI_API_KEY 未配置")
        return 2
    url = base + "/chat/completions"
    proxies = None
    if os.getenv("LLM_TRUST_ENV_PROXY", "").strip().lower() not in ("1", "true", "yes"):
        proxies = {"http": None, "https": None}
    print(f"[direct] POST {url} model={model}")
    try:
        r = requests.post(
            url,
            headers={"Authorization": "Bearer " + key, "Content-Type": "application/json"},
            json={"model": model, "messages": [{"role": "user", "content": "用一句话回复：测试成功。"}]},
            timeout=120,
            proxies=proxies,
        )
    except requests.RequestException as e:
        print("FAIL: 网络错误:", e)
        return 3
    if r.status_code >= 400:
        print("FAIL: HTTP", r.status_code, r.text[:800])
        return 4
    try:
        body = r.json()
        content = (
            body.get("choices", [{}])[0].get("message", {}).get("content", "").strip()
        )
    except ValueError:
        print("FAIL: 响应非 JSON, ct=", r.headers.get("content-type"), "prefix=", (r.text or "")[:300])
        return 5
    print("OK [direct upstream] assistant:", content[:2000] or "(empty)")
    return 0


def verify_http(base: str, wait_ready: int) -> int:
    _load_dotenv()
    key = _service_key()
    base = base.rstrip("/")
    deadline = time.monotonic() + max(0, wait_ready)
    print(f"[http] base={base} wait_ready={wait_ready}s")
    while True:
        try:
            h = requests.get(base + "/api/py/health", timeout=5)
            if h.ok:
                data = h.json()
                if data.get("model_ready") and data.get("status") == "UP":
                    print("OK /api/py/health:", data)
                    break
        except requests.RequestException:
            pass
        if time.monotonic() >= deadline:
            print("FAIL: 超时内服务未就绪（请先 python app.py 或检查 5000 端口）")
            return 10
        time.sleep(2)
    headers = {"Content-Type": "application/json"}
    if key:
        headers["X-API-Key"] = key
    payload = {
        "messages": [
            {"role": "user", "content": "用一句话说明：algorithm-python 的 LLM 服务正常。"}
        ]
    }
    url = base + "/api/py/llm/chat"
    print(f"[http] POST {url}")
    try:
        r = requests.post(url, json=payload, headers=headers, timeout=120)
    except requests.RequestException as e:
        print("FAIL: 请求失败:", e)
        return 11
    try:
        body = r.json()
    except ValueError:
        print("FAIL: HTTP", r.status_code, "非 JSON:", (r.text or "")[:800])
        return 12
    if r.status_code >= 400 or body.get("error"):
        print("FAIL: HTTP", r.status_code, body)
        return 13
    content = (body.get("content") or "").strip()
    print("OK [http /api/py/llm/chat] assistant:", content[:2000] or "(empty)")
    return 0


def main() -> int:
    p = argparse.ArgumentParser(description="Verify algorithm-python layer")
    p.add_argument(
        "--base-url",
        default=os.getenv("ALGO_VERIFY_BASE", "http://127.0.0.1:5000"),
        help="Flask base URL",
    )
    p.add_argument(
        "--wait-ready",
        type=int,
        default=180,
        help="等待 /api/py/health model_ready 的最长时间（秒），0=不等待",
    )
    p.add_argument(
        "--direct-upstream",
        action="store_true",
        help="只测 OPENAI_API_BASE 直连，不经 Flask",
    )
    args = p.parse_args()
    if args.direct_upstream:
        return verify_direct_upstream()
    return verify_http(args.base_url, args.wait_ready)


if __name__ == "__main__":
    raise SystemExit(main())
