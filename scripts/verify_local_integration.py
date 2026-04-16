#!/usr/bin/env python3
"""
本地联调自检：Python 健康 -> Python LLM -> Java 健康 -> Java AI chat/turn（匿名）
不提问、非 0 退出即失败。依赖 requests、仓库内 algorithm-python/.env。

用法（在仓库根目录）：
  python scripts/verify_local_integration.py
  python scripts/verify_local_integration.py --java-base http://localhost:8080 --py-base http://127.0.0.1:5000

环境变量（可选）：
  VERIFY_API_KEY      覆盖 X-API-Key（默认读 algorithm-python/.env 的 APP_SECURITY_API_KEY）
  VERIFY_PYTHON_EXE   启动算法时使用的 python.exe（默认可自动探测 job-rec-lite）
"""
from __future__ import annotations

import argparse
import atexit
import json
import os
import subprocess
import sys
import time
import uuid
from pathlib import Path

import requests

REPO = Path(__file__).resolve().parent.parent
ALGO_ENV = REPO / "algorithm-python" / ".env"


def load_algo_env() -> dict[str, str]:
    out: dict[str, str] = {}
    if not ALGO_ENV.is_file():
        return out
    for line in ALGO_ENV.read_text(encoding="utf-8", errors="replace").splitlines():
        line = line.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        k, v = line.split("=", 1)
        out[k.strip()] = v.strip()
    return out


def step(name: str) -> None:
    print(f"\n=== {name} ===", flush=True)


def fail(code: int, msg: str) -> int:
    print(f"FAIL [{code}]: {msg}", flush=True)
    return code


def resolve_python_exe() -> str:
    env = os.getenv("VERIFY_PYTHON_EXE", "").strip()
    if env and Path(env).is_file():
        return env
    cand = Path.home() / ".conda" / "envs" / "job-rec-lite" / "python.exe"
    if cand.is_file():
        return str(cand)
    return sys.executable


def spawn_algo_process() -> subprocess.Popen:
    cwd = REPO / "algorithm-python"
    exe = resolve_python_exe()
    errlog = REPO / "algorithm-python" / ".verify_algo_stderr.log"
    elog = open(errlog, "wb")
    kwargs: dict = {
        "args": [exe, "app.py"],
        "cwd": str(cwd),
        "stdout": elog,
        "stderr": subprocess.STDOUT,
    }
    proc = subprocess.Popen(**kwargs)
    print(f"Spawned algorithm-python pid={proc.pid} ({exe})", flush=True)
    print(f"Logs: {errlog}", flush=True)

    def _cleanup() -> None:
        try:
            elog.flush()
            elog.close()
        except OSError:
            pass
        if proc.poll() is None:
            proc.terminate()
            try:
                proc.wait(timeout=8)
            except subprocess.TimeoutExpired:
                proc.kill()

    atexit.register(_cleanup)
    return proc


def main() -> int:
    if hasattr(sys.stdout, "reconfigure"):
        try:
            sys.stdout.reconfigure(encoding="utf-8", errors="replace")
        except Exception:
            pass
    if hasattr(sys.stderr, "reconfigure"):
        try:
            sys.stderr.reconfigure(encoding="utf-8", errors="replace")
        except Exception:
            pass

    ap = argparse.ArgumentParser()
    ap.add_argument("--py-base", default=os.getenv("VERIFY_PY_BASE", "http://127.0.0.1:5000"))
    ap.add_argument("--java-base", default=os.getenv("VERIFY_JAVA_BASE", "http://127.0.0.1:8080"))
    ap.add_argument("--skip-llm", action="store_true", help="只测连通，不调上游大模型（节省时间与费用）")
    ap.add_argument("--wait-py", type=int, default=240, help="等待 Python model_ready 秒数")
    ap.add_argument(
        "--auto-start-algo",
        action="store_true",
        help="若 5000 未监听则自动启动 algorithm-python/app.py（结束脚本时尝试终止子进程）",
    )
    args = ap.parse_args()

    if args.auto_start_algo:
        try:
            requests.get(f"{args.py_base.rstrip('/')}/api/py/health", timeout=2)
        except requests.RequestException:
            spawn_algo_process()

    env_map = load_algo_env()
    api_key = os.getenv("VERIFY_API_KEY", "").strip() or env_map.get("APP_SECURITY_API_KEY", "").strip()

    py_base = args.py_base.rstrip("/")
    java_base = args.java_base.rstrip("/")

    step("1) Python /api/py/health（等待 model_ready）")
    deadline = time.monotonic() + max(5, args.wait_py)
    health_data = None
    while time.monotonic() < deadline:
        try:
            r = requests.get(f"{py_base}/api/py/health", timeout=5)
            if r.ok:
                health_data = r.json()
                if health_data.get("status") == "UP" and health_data.get("model_ready"):
                    print(json.dumps(health_data, ensure_ascii=False, indent=2))
                    break
        except requests.RequestException:
            pass
        time.sleep(2)
    else:
        msg = f"Python 在 {args.wait_py}s 内未就绪。请先启动: cd algorithm-python && python app.py"
        if args.auto_start_algo:
            logf = REPO / "algorithm-python" / ".verify_algo_stderr.log"
            if logf.is_file():
                tail = logf.read_text(encoding="utf-8", errors="replace")[-2500:]
                msg += f"\n---- tail {logf} ----\n{tail}"
        return fail(1, msg)

    step("2) Python POST /api/py/recommend/candidates-for-job（雇主推荐与 Java 同源）")
    headers = {"Content-Type": "application/json"}
    if api_key:
        headers["X-API-Key"] = api_key
    try:
        r = requests.post(
            f"{py_base}/api/py/recommend/candidates-for-job",
            headers=headers,
            json={
                "job": {"id": 1, "title": "t", "description": "d"},
                "candidates": [{"user_id": 1, "text": "sample resume text for verification"}],
                "top_k": 3,
            },
            timeout=120,
        )
    except requests.RequestException as e:
        return fail(5, f"candidates-for-job 请求失败: {e}")
    try:
        body = r.json()
    except ValueError:
        return fail(5, f"candidates-for-job 非 JSON: HTTP {r.status_code} {r.text[:500]}")
    if r.status_code >= 400 or body.get("error"):
        return fail(5, f"candidates-for-job HTTP {r.status_code}: {body}")
    if not isinstance(body.get("candidates"), list):
        return fail(5, f"candidates-for-job 响应缺少 candidates 字段: {body}")
    print("candidates-for-job OK (1 人)", flush=True)

    step("2b) Python POST candidates-for-job（>32 人，回归 EMBED_MAX_BATCH 分批）")
    many_cands = [
        {"user_id": i, "text": f"resume text for batch regression user {i}"} for i in range(1, 41)
    ]
    try:
        r2 = requests.post(
            f"{py_base}/api/py/recommend/candidates-for-job",
            headers=headers,
            json={
                "job": {"id": 2, "title": "Senior", "description": "Python batch"},
                "candidates": many_cands,
                "top_k": 10,
            },
            timeout=180,
        )
    except requests.RequestException as e:
        return fail(6, f"candidates-for-job 大批次请求失败: {e}")
    try:
        body2 = r2.json()
    except ValueError:
        return fail(6, f"candidates-for-job 大批次非 JSON: HTTP {r2.status_code} {r2.text[:500]}")
    if r2.status_code >= 400 or body2.get("error"):
        return fail(6, f"candidates-for-job 大批次 HTTP {r2.status_code}: {body2}")
    if not isinstance(body2.get("candidates"), list):
        return fail(6, f"candidates-for-job 大批次缺少 candidates: {body2}")
    if len(body2["candidates"]) < 1:
        return fail(6, "candidates-for-job 大批次应至少返回 1 条")
    print(f"candidates-for-job OK (40 人, returned {len(body2['candidates'])})", flush=True)

    if not args.skip_llm:
        step("3) Python /api/py/llm/chat（Java 会调同一接口）")
        headers = {"Content-Type": "application/json"}
        if api_key:
            headers["X-API-Key"] = api_key
        try:
            r = requests.post(
                f"{py_base}/api/py/llm/chat",
                headers=headers,
                json={"messages": [{"role": "user", "content": "回复一个字：好"}]},
                timeout=180,
            )
        except requests.RequestException as e:
            return fail(2, f"Python LLM 请求失败: {e}")
        try:
            body = r.json()
        except ValueError:
            return fail(2, f"Python LLM 非 JSON: HTTP {r.status_code} {r.text[:500]}")
        if r.status_code >= 400 or body.get("error"):
            return fail(2, f"Python LLM HTTP {r.status_code}: {body}")
        content = (body.get("content") or "").strip()
        print(f"assistant: {content[:500] or '(empty)'}")

    step("4) Java /actuator/health")
    try:
        r = requests.get(f"{java_base}/actuator/health", timeout=10)
    except requests.RequestException as e:
        return fail(3, f"Java 不可达: {e}。请启动 backend-java: mvn spring-boot:run -DskipTests")
    if not r.ok:
        return fail(3, f"Java health HTTP {r.status_code}: {r.text[:400]}")
    print(r.text[:300])

    if not args.skip_llm:
        step("5) Java POST /api/v1/ai/chat/turn（匿名 + deviceSessionId）")
        sid = str(uuid.uuid4())
        payload = {
            "surface": "sidebar",
            "message": "用一句话说明联调成功。",
            "deviceSessionId": sid,
        }
        try:
            r = requests.post(
                f"{java_base}/api/v1/ai/chat/turn",
                headers={"Content-Type": "application/json"},
                json=payload,
                timeout=180,
            )
        except requests.RequestException as e:
            return fail(4, f"Java chat/turn 失败: {e}")
        try:
            body = r.json()
        except ValueError:
            return fail(4, f"Java 非 JSON: HTTP {r.status_code} {r.text[:800]}")
        if r.status_code >= 400:
            return fail(4, f"Java HTTP {r.status_code}: {body}")
        content = body.get("content") or body.get("message")
        if isinstance(content, str):
            print(f"content: {content[:500]}")
        else:
            print(json.dumps(body, ensure_ascii=False, indent=2)[:1200])

    print("\nOK 联调链检查通过。")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
