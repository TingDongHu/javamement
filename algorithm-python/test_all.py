"""
test_all.py — Job Recommendation Lite 一键验证脚本
验证四个关键点：
  1. 后端 Java 接口是否可访问 (GET http://localhost:8080/api/health)
  2. 本地词嵌入模型是否能加载 (sentence-transformers)
  3. 环境变量是否读取正常 (.env via python-dotenv)
  4. 大模型 API 接口是否可用 (OpenAI-compatible API via OPENAI_API_BASE)

运行方式（在 job-rec-lite conda 环境中）：
    conda activate job-rec-lite
    cd algorithm-python
    python test_all.py
"""

import sys
import os

# ─────────────────────────────────────────────────────────────────────────────
# 工具：彩色打印
# ─────────────────────────────────────────────────────────────────────────────
GREEN  = "\033[92m"
RED    = "\033[91m"
YELLOW = "\033[93m"
CYAN   = "\033[96m"
RESET  = "\033[0m"

def ok(msg):    print(f"  {GREEN}✔ PASS{RESET}  {msg}")
def fail(msg):  print(f"  {RED}✘ FAIL{RESET}  {msg}")
def info(msg):  print(f"  {YELLOW}ℹ INFO{RESET}  {msg}")
def section(title):
    print(f"\n{CYAN}{'='*60}{RESET}")
    print(f"{CYAN}  {title}{RESET}")
    print(f"{CYAN}{'='*60}{RESET}")

results = []   # (name, passed)


# ═════════════════════════════════════════════════════════════════════════════
# 测试 1：环境变量读取
# ═════════════════════════════════════════════════════════════════════════════
section("测试 1 / 4 — 环境变量读取 (.env + python-dotenv)")

try:
    from dotenv import load_dotenv
    ok("python-dotenv 导入成功")

    # 加载同目录下的 .env
    env_path = os.path.join(os.path.dirname(__file__), ".env")
    loaded = load_dotenv(dotenv_path=env_path, override=True)

    if loaded:
        ok(f".env 文件加载成功: {env_path}")
    else:
        info(f".env 文件未找到或为空，将使用系统环境变量 ({env_path})")

    # 读取各个键
    checks = {
        "JAVA_BACKEND_URL": os.getenv("JAVA_BACKEND_URL"),
        "OPENAI_API_BASE":  os.getenv("OPENAI_API_BASE"),
        "OPENAI_API_KEY":   os.getenv("OPENAI_API_KEY"),
        "MODEL_NAME":       os.getenv("MODEL_NAME"),
        "EMBEDDING_MODEL":  os.getenv("EMBEDDING_MODEL"),
        "FLASK_PORT":       os.getenv("FLASK_PORT"),
    }
    all_present = True
    for key, val in checks.items():
        if val:
            ok(f"{key} = {val[:40]}{'...' if len(val) > 40 else ''}")
        else:
            fail(f"{key} 未设置（为空）")
            all_present = False

    results.append(("环境变量读取", all_present))

except Exception as e:
    fail(f"环境变量测试异常: {e}")
    results.append(("环境变量读取", False))


# ═════════════════════════════════════════════════════════════════════════════
# 测试 2：后端 Java 接口可访问性
# ═════════════════════════════════════════════════════════════════════════════
section("测试 2 / 4 — 后端 Java 接口可访问性")

try:
    import urllib.request
    import json as _json

    java_url = os.getenv("JAVA_BACKEND_URL", "http://localhost:8080")
    health_url = f"{java_url}/api/health"
    info(f"请求地址: {health_url}")

    req = urllib.request.Request(health_url, headers={"Accept": "application/json"})
    with urllib.request.urlopen(req, timeout=5) as resp:
        status_code = resp.status
        body = _json.loads(resp.read().decode("utf-8"))

    if status_code == 200:
        ok(f"HTTP {status_code} — Java 后端响应正常")
        ok(f"响应内容: {body}")
        results.append(("Java 接口可访问", True))
    else:
        fail(f"HTTP {status_code} — 非预期状态码")
        results.append(("Java 接口可访问", False))

except urllib.error.URLError as e:
    fail(f"连接失败: {e.reason}")
    info("请确认 Java 后端已启动 (mvn spring-boot:run 或 java -jar ...)")
    info(f"预期地址: {os.getenv('JAVA_BACKEND_URL', 'http://localhost:8080')}/api/health")
    results.append(("Java 接口可访问", False))
except Exception as e:
    fail(f"Java 接口测试异常: {e}")
    results.append(("Java 接口可访问", False))


# ═════════════════════════════════════════════════════════════════════════════
# 测试 3：本地词嵌入模型加载
# ═════════════════════════════════════════════════════════════════════════════
section("测试 3 / 4 — 本地词嵌入模型加载 (sentence-transformers)")

try:
    model_name = os.getenv("EMBEDDING_MODEL", "all-MiniLM-L6-v2")
    info(f"目标模型: {model_name}")
    info("首次运行会自动从 HuggingFace 下载模型（约 80 MB），请耐心等待...")

    from sentence_transformers import SentenceTransformer
    ok("sentence-transformers 导入成功")

    model = SentenceTransformer(model_name)
    ok(f"模型 [{model_name}] 加载成功")

    # 简单推理验证
    test_sentences = ["我擅长 Python 开发", "寻找数据分析岗位"]
    embeddings = model.encode(test_sentences)
    ok(f"编码测试通过 — 输出维度: {embeddings.shape}  (句子数 × 向量维度)")

    # 计算余弦相似度
    from sklearn.metrics.pairwise import cosine_similarity
    sim = cosine_similarity([embeddings[0]], [embeddings[1]])[0][0]
    ok(f"余弦相似度计算正常: similarity = {sim:.4f}")

    results.append(("词嵌入模型加载", True))

except Exception as e:
    fail(f"模型加载/推理异常: {e}")
    info("如遇网络问题，可手动下载模型或配置 HF_ENDPOINT 镜像源")
    results.append(("词嵌入模型加载", False))


# ═════════════════════════════════════════════════════════════════════════════
# 测试 4：大模型 API 接口连通性 (OpenAI-compatible)
# ═════════════════════════════════════════════════════════════════════════════
section("测试 4 / 4 — 大模型 API 接口连通性 (OpenAI-compatible)")

try:
    api_base  = os.getenv("OPENAI_API_BASE", "https://api.openai.com/v1")
    api_key   = os.getenv("OPENAI_API_KEY", "")
    model_llm = os.getenv("MODEL_NAME", "gpt-3.5-turbo")

    info(f"API Base : {api_base}")
    info(f"Model    : {model_llm}")
    info(f"API Key  : {api_key[:12]}...（已隐藏）" if api_key else "API Key  : 未设置")

    if not api_key or api_key.startswith("sk-your"):
        fail("OPENAI_API_KEY 未配置真实值，跳过网络请求")
        results.append(("大模型 API 连通", False))
    else:
        import urllib.request
        import json as _json

        # 调用 chat/completions 发送一条简单消息
        payload = _json.dumps({
            "model": model_llm,
            "messages": [
                {"role": "system", "content": "你是一个助手，请简短回答。"},
                {"role": "user",   "content": "请用一句话介绍你自己。"}
            ],
            "max_tokens": 100,
            "temperature": 0.7,
        }).encode("utf-8")

        chat_url = f"{api_base.rstrip('/')}/chat/completions"
        info(f"请求地址: {chat_url}")

        req = urllib.request.Request(
            chat_url,
            data=payload,
            headers={
                "Content-Type": "application/json",
                "Authorization": f"Bearer {api_key}",
            },
            method="POST",
        )

        with urllib.request.urlopen(req, timeout=30) as resp:
            status_code = resp.status
            body = _json.loads(resp.read().decode("utf-8"))

        if status_code == 200 and "choices" in body:
            reply = body["choices"][0]["message"]["content"].strip()
            used_model = body.get("model", model_llm)
            ok(f"HTTP {status_code} — 大模型 API 响应正常")
            ok(f"使用模型: {used_model}")
            ok(f"模型回复: {reply[:80]}{'...' if len(reply) > 80 else ''}")
            results.append(("大模型 API 连通", True))
        else:
            fail(f"HTTP {status_code} — 响应异常: {body}")
            results.append(("大模型 API 连通", False))

except urllib.error.HTTPError as e:
    err_body = e.read().decode("utf-8") if e.fp else str(e)
    fail(f"HTTP 错误 {e.code}: {err_body[:200]}")
    info("请检查 OPENAI_API_KEY 是否有效，以及 OPENAI_API_BASE 是否正确")
    results.append(("大模型 API 连通", False))
except urllib.error.URLError as e:
    fail(f"网络连接失败: {e.reason}")
    info("请检查 OPENAI_API_BASE 地址是否可达，或网络是否正常")
    results.append(("大模型 API 连通", False))
except Exception as e:
    fail(f"大模型 API 测试异常: {e}")
    results.append(("大模型 API 连通", False))


# ═════════════════════════════════════════════════════════════════════════════
# 汇总
# ═════════════════════════════════════════════════════════════════════════════
section("测试汇总")

passed = sum(1 for _, r in results if r)
total  = len(results)

for name, r in results:
    if r:
        ok(name)
    else:
        fail(name)

print()
if passed == total:
    print(f"{GREEN}  全部 {total} 项测试通过 🎉  环境准备就绪！{RESET}")
    sys.exit(0)
else:
    print(f"{RED}  {passed}/{total} 项通过，请根据上方提示修复问题。{RESET}")
    sys.exit(1)
