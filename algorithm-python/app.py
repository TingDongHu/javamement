"""
Job Recommendation Lite - Flask Backend
算法服务主入口，提供职位推荐 API 接口
"""

import json
import logging
import os
import threading
from typing import Any, Dict, List, Optional

import numpy as np
import requests
from dotenv import load_dotenv
from flask import Flask, Response, jsonify, request, stream_with_context
from flask_cors import CORS

load_dotenv()

from embedding_config import embedding_model_name, load_sentence_transformer

# 与 Java app.security.api-key 对齐；未设 SERVICE_API_KEY 时回退 APP_SECURITY_API_KEY（与 scripts/.env 一致）
SERVICE_API_KEY = (
    os.getenv("SERVICE_API_KEY", "").strip()
    or os.getenv("APP_SECURITY_API_KEY", "").strip()
)

logging.basicConfig(
    level=os.getenv("LOG_LEVEL", "INFO").upper(),
    format="%(asctime)s %(levelname)s [%(name)s] %(message)s",
)
log = logging.getLogger("algorithm-python")

# ── 配置 ──────────────────────────────────────────────────────────────────────
JAVA_BACKEND_URL = os.getenv("JAVA_BACKEND_URL", "http://localhost:8080")
OPENAI_API_KEY = os.getenv("OPENAI_API_KEY", "").strip()
OPENAI_API_BASE = os.getenv("OPENAI_API_BASE", "https://api.openai.com/v1").strip().rstrip("/")
# 聊天补全（与 .env.example MODEL_NAME）；勿与 EMBEDDING_MODEL 混用
CHAT_MODEL = os.getenv("MODEL_NAME", "gpt-4o-mini").strip()
EMBEDDING_MODEL_NAME = embedding_model_name()
DEBUG_MODE = os.getenv("FLASK_DEBUG", "false").lower() == "true"
# LLM 网关
LLM_MAX_MESSAGES = int(os.getenv("LLM_MAX_MESSAGES", "32"))
LLM_MAX_MESSAGE_CHARS = int(os.getenv("LLM_MAX_MESSAGE_CHARS", "12000"))
LLM_TIMEOUT_SEC = int(os.getenv("LLM_TIMEOUT_SEC", "120"))
# 默认识别并绕过 HTTP(S)_PROXY：本机/clash 等代理常对 Deer/OpenAI 返回空正文，导致 r.json() 报 Expecting value
LLM_TRUST_ENV_PROXY = os.getenv("LLM_TRUST_ENV_PROXY", "").strip().lower() in ("1", "true", "yes")


def _llm_request_proxies():
    if LLM_TRUST_ENV_PROXY:
        return None
    return {"http": None, "https": None}


# 请求体上限（字节），防止 DoS
MAX_CONTENT_BYTES = int(os.getenv("FLASK_MAX_CONTENT_LENGTH", str(2 * 1024 * 1024)))
# embed 批大小与单条文本长度
EMBED_MAX_BATCH = int(os.getenv("EMBED_MAX_BATCH", "32"))
EMBED_MAX_TEXT_CHARS = int(os.getenv("EMBED_MAX_TEXT_CHARS", "8000"))
# recommend（与 Java app.recommend.max-jobs 对齐，防止单次请求过大）
RECOMMEND_MAX_TOP_K = int(os.getenv("RECOMMEND_MAX_TOP_K", "50"))
RECOMMEND_MAX_RESUME_CHARS = int(os.getenv("RECOMMEND_MAX_RESUME_CHARS", "100000"))
RECOMMEND_MAX_JOBS = int(os.getenv("RECOMMEND_MAX_JOBS", "500"))

# CORS（生产由 CORS_ORIGINS 白名单控制；开发可留空表示反射 Origin）
_cors_origins = os.getenv("CORS_ORIGINS", "").strip()
if _cors_origins:
    _origins_list = [o.strip() for o in _cors_origins.split(",") if o.strip()]
else:
    _origins_list = "*"

app = Flask(__name__)
app.config["MAX_CONTENT_LENGTH"] = MAX_CONTENT_BYTES
CORS(app, resources={r"/api/*": {"origins": _origins_list}})


@app.before_request
def _require_service_api_key():
    """健康/就绪检查可匿名；其余 /api/py/* 在配置了 SERVICE_API_KEY 时需 X-API-Key。"""
    path = request.path or ""
    if not path.startswith("/api/py"):
        return None
    if path.startswith("/api/py/health") or path.startswith("/api/py/ready"):
        return None
    if not SERVICE_API_KEY:
        return None
    key = request.headers.get("X-API-Key", "")
    if key != SERVICE_API_KEY:
        return jsonify({"error": "unauthorized", "code": "INVALID_API_KEY"}), 401
    return None


# ── 嵌入模型：进程内单例（每 Gunicorn worker 各一份）──────────────────────────
_model_lock = threading.Lock()
_embedding_model: Optional[Any] = None
_model_ready = threading.Event()


def preload_model() -> None:
    """在 worker 启动时预加载，避免首个请求冷启动。"""
    global _embedding_model
    with _model_lock:
        if _embedding_model is not None:
            return
        log.info("Loading embedding model: %s", EMBEDDING_MODEL_NAME)
        _embedding_model = load_sentence_transformer()
        _model_ready.set()
        log.info("Embedding model ready")


def get_model():
    if _embedding_model is None:
        preload_model()
    assert _embedding_model is not None
    return _embedding_model


def _validate_texts(texts: List[str]) -> Optional[tuple]:
    """返回 (error_message, status_code) 或 None 表示通过。"""
    if len(texts) > EMBED_MAX_BATCH:
        return (
            f"texts 条数超过上限 {EMBED_MAX_BATCH}",
            400,
        )
    for i, t in enumerate(texts):
        if not isinstance(t, str):
            return (f"texts[{i}] 必须为字符串", 400)
        if len(t) > EMBED_MAX_TEXT_CHARS:
            return (
                f"texts[{i}] 长度超过上限 {EMBED_MAX_TEXT_CHARS}",
                400,
            )
    return None


# ── 健康检查 ──────────────────────────────────────────────────────────────────
@app.route("/api/py/health", methods=["GET"])
def health():
    """Python 算法服务健康检查"""
    return jsonify(
        {
            "status": "UP",
            "service": "algorithm-python",
            "java_backend": JAVA_BACKEND_URL,
            "embedding_model": EMBEDDING_MODEL_NAME,
            "chat_model": CHAT_MODEL,
            "llm_configured": bool(OPENAI_API_KEY),
            "model_ready": _model_ready.is_set(),
        }
    )


@app.route("/api/py/ready", methods=["GET"])
def ready():
    """Kubernetes readiness：模型未加载完成则 503。"""
    if not _model_ready.is_set():
        return jsonify({"status": "NOT_READY", "service": "algorithm-python"}), 503
    return jsonify({"status": "READY", "service": "algorithm-python"})


# ── 词嵌入 / 相似度 ────────────────────────────────────────────────────────────
@app.route("/api/py/embed", methods=["POST"])
def embed():
    """
    请求体: { "texts": ["文本1", "文本2", ...] }
    返回:   { "embeddings": [[...], [...], ...] }
    """
    data = request.get_json(force=True, silent=True)
    if data is None:
        return jsonify({"error": "请求体须为 JSON"}), 400
    texts = data.get("texts", [])
    if not texts:
        return jsonify({"error": "texts 字段不能为空"}), 400
    if not isinstance(texts, list):
        return jsonify({"error": "texts 必须为数组"}), 400

    err = _validate_texts(texts)
    if err:
        return jsonify({"error": err[0]}), err[1]

    try:
        model = get_model()
        embeddings = model.encode(texts).tolist()
        return jsonify({"embeddings": embeddings, "model": EMBEDDING_MODEL_NAME})
    except Exception as e:
        log.exception("embed failed")
        return jsonify({"error": str(e)}), 500


# ── 职位推荐：由 Java 提供职位列表后算相似度（见 data-recommend 集成）──────────
@app.route("/api/py/recommend", methods=["POST"])
def recommend():
    """
    请求体: { "resume": "...", "top_k": 5, "jobs": [ {"id", "title", "description"?}, ... ] }
    若提供 jobs 则按嵌入相似度排序；否则返回说明错误。
    使用与 embed、职位回填相同的 EMBEDDING_MODEL（embedding_config / get_model）。
    """
    data = request.get_json(force=True, silent=True)
    if data is None:
        return jsonify({"error": "请求体须为 JSON"}), 400
    resume = data.get("resume", "")
    top_k = int(data.get("top_k", 5))
    jobs = data.get("jobs")

    if not resume:
        return jsonify({"error": "resume 字段不能为空"}), 400
    if len(resume) > RECOMMEND_MAX_RESUME_CHARS:
        return (
            jsonify({"error": f"resume 长度超过上限 {RECOMMEND_MAX_RESUME_CHARS}"}),
            400,
        )
    if top_k < 1 or top_k > RECOMMEND_MAX_TOP_K:
        return (
            jsonify({"error": f"top_k 须在 1..{RECOMMEND_MAX_TOP_K} 之间"}),
            400,
        )

    if jobs is None or not isinstance(jobs, list):
        return (
            jsonify(
                {
                    "error": "jobs 须为数组：由 Java 后端传入职位列表",
                }
            ),
            400,
        )

    if len(jobs) == 0:
        return jsonify({"jobs": [], "resume_length": len(resume)})

    if len(jobs) > RECOMMEND_MAX_JOBS:
        return (
            jsonify(
                {
                    "error": f"jobs 条数超过上限 {RECOMMEND_MAX_JOBS}（请与 Java app.recommend.max-jobs 一致）",
                }
            ),
            400,
        )

    try:
        model = get_model()
        texts = [resume]
        for j in jobs:
            title = (j.get("title") or "") if isinstance(j, dict) else ""
            desc = (j.get("description") or "") if isinstance(j, dict) else ""
            texts.append(f"{title}\n{desc}".strip() or title)

        emb = model.encode(texts)
        resume_vec = emb[0]
        job_vecs = emb[1:]
        resume_norm = np.linalg.norm(resume_vec)
        scores = []
        for i, jv in enumerate(job_vecs):
            denom = resume_norm * np.linalg.norm(jv) + 1e-9
            sim = float(np.dot(resume_vec, jv) / denom)
            jid = jobs[i].get("id") if isinstance(jobs[i], dict) else None
            title = jobs[i].get("title", "") if isinstance(jobs[i], dict) else ""
            scores.append({"job_id": jid, "title": title, "score": round(sim, 4)})

        scores.sort(key=lambda x: x["score"], reverse=True)
        return jsonify({"jobs": scores[:top_k], "resume_length": len(resume)})
    except Exception as e:
        log.exception("recommend failed")
        return jsonify({"error": str(e)}), 500


@app.route("/api/py/recommend/candidates-for-job", methods=["POST"])
def candidates_for_job():
    """
    请求体: { "job": {"id", "title", "description"?}, "candidates": [{"user_id", "text"}, ...], "top_k": 10 }
    用职位向量与各候选人简历+期望文本向量算 cosine，返回与 recommend 对称的 Top-K（按职位→人）。
    """
    data = request.get_json(force=True, silent=True)
    if data is None:
        return jsonify({"error": "请求体须为 JSON"}), 400
    job = data.get("job")
    candidates = data.get("candidates")
    top_k = int(data.get("top_k", 10))

    if not job or not isinstance(job, dict):
        return jsonify({"error": "job 须为对象（含 id、title、description）"}), 400
    if candidates is None or not isinstance(candidates, list):
        return jsonify({"error": "candidates 须为数组"}), 400
    if top_k < 1 or top_k > RECOMMEND_MAX_TOP_K:
        return (
            jsonify({"error": f"top_k 须在 1..{RECOMMEND_MAX_TOP_K} 之间"}),
            400,
        )
    if len(candidates) > RECOMMEND_MAX_JOBS:
        return (
            jsonify({"error": f"candidates 条数超过上限 {RECOMMEND_MAX_JOBS}"}),
            400,
        )

    job_text = _job_text_for_embed(job)
    if not job_text:
        return jsonify({"error": "job 标题与描述均为空，无法编码"}), 400
    if len(job_text) > EMBED_MAX_TEXT_CHARS:
        return (
            jsonify({"error": f"job 文本长度超过嵌入上限 {EMBED_MAX_TEXT_CHARS}"}),
            400,
        )

    # (user_id, text)，仅非空简历；与 Java 池规模（可达数百人）无关，encode 按 EMBED_MAX_BATCH 分批
    pairs: List[tuple[int, str]] = []
    for i, c in enumerate(candidates):
        if not isinstance(c, dict):
            return jsonify({"error": f"candidates[{i}] 须为对象"}), 400
        uid = c.get("user_id")
        if uid is None:
            return jsonify({"error": f"candidates[{i}] 缺少 user_id"}), 400
        txt = c.get("text") if isinstance(c.get("text"), str) else ""
        if len(txt) > RECOMMEND_MAX_RESUME_CHARS:
            return (
                jsonify(
                    {
                        "error": f"candidates[{i}] text 长度超过上限 {RECOMMEND_MAX_RESUME_CHARS}",
                    }
                ),
                400,
            )
        if not txt.strip():
            continue
        if len(txt) > EMBED_MAX_TEXT_CHARS:
            return (
                jsonify(
                    {
                        "error": f"candidates[{i}] text 长度超过嵌入上限 {EMBED_MAX_TEXT_CHARS}",
                    }
                ),
                400,
            )
        pairs.append((int(uid), txt))

    if not pairs:
        return jsonify({"candidates": [], "job_id": job.get("id")})

    try:
        model = get_model()
        job_vec = model.encode([job_text])[0]
        job_norm = float(np.linalg.norm(job_vec)) + 1e-9
        scores: List[Dict[str, Any]] = []
        for start in range(0, len(pairs), EMBED_MAX_BATCH):
            batch = pairs[start : start + EMBED_MAX_BATCH]
            texts_batch = [b[1] for b in batch]
            emb = model.encode(texts_batch)
            for row, (uid, _) in enumerate(batch):
                iv = emb[row]
                denom = job_norm * (float(np.linalg.norm(iv)) + 1e-9)
                sim = float(np.dot(job_vec, iv) / denom)
                scores.append({"user_id": uid, "score": round(sim, 4)})
        scores.sort(key=lambda x: x["score"], reverse=True)
        return jsonify({"candidates": scores[:top_k], "job_id": job.get("id")})
    except Exception as e:
        log.exception("candidates-for-job failed")
        return jsonify({"error": str(e)}), 500


def _job_text_for_embed(j: Any) -> str:
    if not isinstance(j, dict):
        return ""
    title = (j.get("title") or "") if isinstance(j, dict) else ""
    desc = (j.get("description") or "") if isinstance(j, dict) else ""
    return (f"{title}\n{desc}".strip() or title).strip()


@app.route("/api/py/recommend/job-similar-batch", methods=["POST"])
def job_similar_batch():
    """
    请求体: { "jobs": [ {"id", "title", "description"?}, ... ], "top_k": 8 }
    返回: { "edges": [ { "source_id": int, "similar": [ {"job_id", "score", "rank"}, ... ] }, ... ] }
    """
    data = request.get_json(force=True, silent=True)
    if data is None:
        return jsonify({"error": "请求体须为 JSON"}), 400
    jobs = data.get("jobs")
    if jobs is None or not isinstance(jobs, list):
        return jsonify({"error": "jobs 须为数组"}), 400
    top_k = int(data.get("top_k", 8))
    if top_k < 1 or top_k > RECOMMEND_MAX_TOP_K:
        return (
            jsonify({"error": f"top_k 须在 1..{RECOMMEND_MAX_TOP_K} 之间"}),
            400,
        )
    if len(jobs) > RECOMMEND_MAX_JOBS:
        return (
            jsonify({"error": f"jobs 条数超过上限 {RECOMMEND_MAX_JOBS}"}),
            400,
        )
    if len(jobs) == 0:
        return jsonify({"edges": []})

    try:
        model = get_model()
        texts = [_job_text_for_embed(j) for j in jobs]
        emb = model.encode(texts)
        n = len(jobs)
        edges: List[Dict[str, Any]] = []
        norms = np.linalg.norm(emb, axis=1)
        for i in range(n):
            jid_i = jobs[i].get("id") if isinstance(jobs[i], dict) else None
            vec_i = emb[i]
            ni = float(norms[i]) + 1e-9
            pairs: List[tuple] = []
            for j in range(n):
                if i == j:
                    continue
                denom = ni * (float(norms[j]) + 1e-9)
                sim = float(np.dot(vec_i, emb[j]) / denom)
                pairs.append((j, sim))
            pairs.sort(key=lambda x: -x[1])
            similar: List[Dict[str, Any]] = []
            for rank, (jj, sim) in enumerate(pairs[:top_k], start=1):
                ja = jobs[jj] if isinstance(jobs[jj], dict) else {}
                similar.append(
                    {
                        "job_id": ja.get("id"),
                        "score": round(sim, 4),
                        "rank": rank,
                    }
                )
            edges.append({"source_id": jid_i, "similar": similar})
        return jsonify({"edges": edges})
    except Exception as e:
        log.exception("job_similar_batch failed")
        return jsonify({"error": str(e)}), 500


@app.route("/api/py/recommend/job-similar-one", methods=["POST"])
def job_similar_one():
    """
    请求体: { "source": {id,title,description}, "candidates": [...], "top_k": 8 }
    返回: { "similar": [ {"job_id", "title"?, "score"}, ... ] }
    """
    data = request.get_json(force=True, silent=True)
    if data is None:
        return jsonify({"error": "请求体须为 JSON"}), 400
    source = data.get("source")
    candidates = data.get("candidates")
    if not isinstance(source, dict):
        return jsonify({"error": "source 须为对象"}), 400
    if candidates is None or not isinstance(candidates, list):
        return jsonify({"error": "candidates 须为数组"}), 400
    top_k = int(data.get("top_k", 8))
    if top_k < 1 or top_k > RECOMMEND_MAX_TOP_K:
        return (
            jsonify({"error": f"top_k 须在 1..{RECOMMEND_MAX_TOP_K} 之间"}),
            400,
        )
    if len(candidates) > RECOMMEND_MAX_JOBS:
        return (
            jsonify({"error": f"candidates 条数超过上限 {RECOMMEND_MAX_JOBS}"}),
            400,
        )
    if len(candidates) == 0:
        return jsonify({"similar": []})

    try:
        model = get_model()
        texts = [_job_text_for_embed(source)] + [_job_text_for_embed(j) for j in candidates]
        emb = model.encode(texts)
        src_vec = emb[0]
        norm_s = float(np.linalg.norm(src_vec)) + 1e-9
        scores: List[Dict[str, Any]] = []
        for idx, j in enumerate(candidates):
            if not isinstance(j, dict):
                continue
            jv = emb[idx + 1]
            denom = norm_s * (float(np.linalg.norm(jv)) + 1e-9)
            sim = float(np.dot(src_vec, jv) / denom)
            scores.append(
                {
                    "job_id": j.get("id"),
                    "title": j.get("title") or "",
                    "score": round(sim, 4),
                }
            )
        scores.sort(key=lambda x: -x["score"])
        return jsonify({"similar": scores[:top_k]})
    except Exception as e:
        log.exception("job_similar_one failed")
        return jsonify({"error": str(e)}), 500


def _validate_llm_messages(messages: Any) -> Optional[tuple]:
    if not isinstance(messages, list) or len(messages) == 0:
        return ("messages 须为非空数组", 400)
    if len(messages) > LLM_MAX_MESSAGES:
        return (f"messages 条数超过上限 {LLM_MAX_MESSAGES}", 400)
    roles = {"system", "user", "assistant"}
    for i, m in enumerate(messages):
        if not isinstance(m, dict):
            return (f"messages[{i}] 须为对象", 400)
        role = m.get("role")
        content = m.get("content")
        if role not in roles:
            return (f"messages[{i}].role 无效", 400)
        if not isinstance(content, str):
            return (f"messages[{i}].content 须为字符串", 400)
        if len(content) > LLM_MAX_MESSAGE_CHARS:
            return (
                f"messages[{i}] 长度超过上限 {LLM_MAX_MESSAGE_CHARS}",
                400,
            )
    return None


@app.route("/api/py/llm/chat", methods=["POST"])
def llm_chat():
    """
    OpenAI 兼容 chat/completions。请求体: { "messages": [ {"role","content"}, ... ] }
    返回: { "content": "...", "model": "..." }
    密钥与模型来自 OPENAI_API_KEY、OPENAI_API_BASE、MODEL_NAME（见 .env）。
    """
    if not OPENAI_API_KEY:
        return (
            jsonify({"error": "未配置 OPENAI_API_KEY", "code": "LLM_NOT_CONFIGURED"}),
            503,
        )
    data = request.get_json(force=True, silent=True)
    if data is None:
        return jsonify({"error": "请求体须为 JSON"}), 400
    messages = data.get("messages")
    err = _validate_llm_messages(messages)
    if err:
        return jsonify({"error": err[0]}), err[1]
    url = OPENAI_API_BASE + "/chat/completions"
    payload: Dict[str, Any] = {
        "model": CHAT_MODEL,
        "messages": messages,
    }
    try:
        r = requests.post(
            url,
            headers={
                "Authorization": "Bearer " + OPENAI_API_KEY,
                "Content-Type": "application/json",
            },
            json=payload,
            timeout=LLM_TIMEOUT_SEC,
            proxies=_llm_request_proxies(),
        )
        if r.status_code >= 400:
            log.warning("llm upstream %s: %s", r.status_code, r.text[:500])
            return (
                jsonify(
                    {
                        "error": "上游 LLM 错误",
                        "code": "LLM_UPSTREAM",
                        "status": r.status_code,
                    }
                ),
                502,
            )
        ct = (r.headers.get("content-type") or "").lower()
        if "application/json" not in ct:
            log.warning(
                "llm non-json ok response ct=%s len=%s prefix=%s",
                ct,
                len(r.text or ""),
                (r.text or "")[:400],
            )
            return (
                jsonify(
                    {
                        "error": "上游返回非 JSON（可检查本机代理或 OPENAI_API_BASE）",
                        "code": "LLM_BAD_RESPONSE",
                    }
                ),
                502,
            )
        if not (r.text or "").strip():
            log.warning("llm empty body with status 200")
            return (
                jsonify({"error": "上游返回空正文", "code": "LLM_EMPTY_BODY"}),
                502,
            )
        try:
            body = r.json()
        except ValueError as ve:
            log.warning(
                "llm json parse error: %s prefix=%s",
                ve,
                (r.text or "")[:400],
            )
            return (
                jsonify(
                    {
                        "error": "上游 JSON 解析失败（常见：系统 HTTP_PROXY；默认已绕代理，需走代理时设 LLM_TRUST_ENV_PROXY=1）",
                        "code": "LLM_PARSE",
                    }
                ),
                502,
            )
        content = (
            body.get("choices", [{}])[0]
            .get("message", {})
            .get("content", "")
        )
        return jsonify({"content": content, "model": CHAT_MODEL})
    except requests.RequestException as e:
        log.exception("llm request failed")
        return jsonify({"error": str(e), "code": "LLM_NETWORK"}), 502


@app.route("/api/py/llm/chat/stream", methods=["POST"])
def llm_chat_stream():
    """
    OpenAI 流式 chat/completions，将增量以 SSE 行转发给 Java：
    data: {"c":"片段"}\n\n ，结束 data: [DONE]\n\n
    """
    if not OPENAI_API_KEY:
        return (
            jsonify({"error": "未配置 OPENAI_API_KEY", "code": "LLM_NOT_CONFIGURED"}),
            503,
        )
    data = request.get_json(force=True, silent=True)
    if data is None:
        return jsonify({"error": "请求体须为 JSON"}), 400
    messages = data.get("messages")
    err = _validate_llm_messages(messages)
    if err:
        return jsonify({"error": err[0]}), err[1]
    url = OPENAI_API_BASE + "/chat/completions"
    payload: Dict[str, Any] = {
        "model": CHAT_MODEL,
        "messages": messages,
        "stream": True,
    }

    def generate():
        try:
            with requests.post(
                url,
                headers={
                    "Authorization": "Bearer " + OPENAI_API_KEY,
                    "Content-Type": "application/json",
                },
                json=payload,
                stream=True,
                timeout=LLM_TIMEOUT_SEC,
                proxies=_llm_request_proxies(),
            ) as r:
                if r.status_code >= 400:
                    yield f"data: {json.dumps({'error': 'upstream', 'status': r.status_code})}\n\n"
                    return
                # 上游 SSE 常为 text/event-stream 且无 charset；decode_unicode 易误用 ISO-8859-1，必须按 UTF-8 解字节
                for raw in r.iter_lines(decode_unicode=False):
                    if not raw:
                        continue
                    try:
                        line = raw.decode("utf-8").strip()
                    except UnicodeDecodeError:
                        line = raw.decode("utf-8", errors="replace").strip()
                    if not line.startswith("data:"):
                        continue
                    chunk = line[5:].strip()
                    if chunk == "[DONE]":
                        yield "data: [DONE]\n\n"
                        break
                    try:
                        obj = json.loads(chunk)
                        delta = (
                            obj.get("choices", [{}])[0]
                            .get("delta", {})
                            .get("content", "")
                        ) or ""
                        if delta:
                            yield f"data: {json.dumps({'c': delta}, ensure_ascii=False)}\n\n"
                    except json.JSONDecodeError:
                        continue
        except requests.RequestException as e:
            log.exception("llm stream request failed")
            yield f"data: {json.dumps({'error': str(e), 'code': 'LLM_NETWORK'})}\n\n"

    return Response(
        stream_with_context(generate()),
        mimetype="text/event-stream; charset=utf-8",
        headers={"Cache-Control": "no-cache", "X-Accel-Buffering": "no"},
    )


# ── 启动 ──────────────────────────────────────────────────────────────────────
if __name__ == "__main__":
    port = int(os.getenv("FLASK_PORT", "5000"))
    preload_model()
    log.info("Flask dev server: http://0.0.0.0:%s", port)
    log.info("JAVA_BACKEND_URL=%s", JAVA_BACKEND_URL)
    app.run(host="0.0.0.0", port=port, debug=DEBUG_MODE)
