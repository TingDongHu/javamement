"""Pytest：避免 CI 下载真实 sentence-transformers 模型。"""
import os
import threading

# 必须在 import app 之前执行：覆盖本地 .env 中的 APP_SECURITY_API_KEY，否则鉴权 401
os.environ["SERVICE_API_KEY"] = ""
os.environ["APP_SECURITY_API_KEY"] = ""

import numpy as np
import pytest


@pytest.fixture(autouse=True)
def fake_embedding_model(monkeypatch):
    import app as app_mod

    class _FakeModel:
        def encode(self, texts):
            if isinstance(texts, str):
                texts = [texts]
            n = len(texts)
            return np.eye(min(n, 4), 4)[:n] if n else np.zeros((0, 4))

    monkeypatch.setattr(app_mod, "_embedding_model", _FakeModel())
    ev = threading.Event()
    ev.set()
    monkeypatch.setattr(app_mod, "_model_ready", ev)
