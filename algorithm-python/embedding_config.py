"""
SentenceTransformer 加载配置（app.py 与离线脚本共用）。

默认 jinaai/jina-embeddings-v2-base-zh 需 trust_remote_code；
gated 模型请设置 HF_TOKEN 或执行 huggingface-cli login。

EMBEDDING_MODEL 可为 HuggingFace id，或本机已下载模型目录的绝对/相对路径。
"""

from __future__ import annotations

import logging
import os
from typing import Any

DEFAULT_EMBEDDING_MODEL = "jinaai/jina-embeddings-v2-base-zh"

_log = logging.getLogger(__name__)


def _algorithm_python_root() -> str:
    """本仓库 algorithm-python 根目录（与 app.py、.env 同级）。"""
    return os.path.dirname(os.path.abspath(__file__))


def embedding_model_name() -> str:
    return os.getenv("EMBEDDING_MODEL", DEFAULT_EMBEDDING_MODEL).strip()


def resolve_embedding_model_ref() -> str:
    """HuggingFace id，或本机目录的绝对/相对路径。

    相对路径相对于 algorithm-python 根目录解析（例如 ``model/jinaai/jina-embeddings-v2-base-zh``），
    便于与仓库内 ``model/`` 目录一起迁移。
    """
    raw = embedding_model_name()
    if not raw:
        return DEFAULT_EMBEDDING_MODEL
    expanded = os.path.normpath(os.path.expanduser(raw))
    if os.path.isabs(expanded) and os.path.isdir(expanded):
        return expanded
    if not os.path.isabs(expanded):
        anchored = os.path.normpath(os.path.join(_algorithm_python_root(), expanded))
        if os.path.isdir(anchored):
            return anchored
    if os.path.isdir(expanded):
        return os.path.abspath(expanded)
    return raw


def embedding_trust_remote_code() -> bool:
    v = os.getenv("EMBEDDING_TRUST_REMOTE_CODE", "true").strip().lower()
    return v not in ("0", "false", "no")


def apply_embedding_max_seq_length(model: Any) -> None:
    raw = os.getenv("EMBEDDING_MAX_SEQ_LENGTH", "").strip()
    if not raw:
        return
    try:
        model.max_seq_length = int(raw)
    except ValueError:
        pass


def load_sentence_transformer():
    from sentence_transformers import SentenceTransformer

    ref = resolve_embedding_model_ref()
    _log.info("Loading embedding model: %s", ref)

    model = SentenceTransformer(
        ref,
        trust_remote_code=embedding_trust_remote_code(),
    )
    apply_embedding_max_seq_length(model)
    return model
