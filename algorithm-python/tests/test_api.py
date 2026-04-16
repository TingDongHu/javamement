import json

import pytest

from app import app


@pytest.fixture
def client():
    app.config["TESTING"] = True
    with app.test_client() as c:
        yield c


def test_health(client):
    r = client.get("/api/py/health")
    assert r.status_code == 200
    body = r.get_json()
    assert body["status"] == "UP"


def test_ready(client):
    r = client.get("/api/py/ready")
    assert r.status_code == 200


def test_embed_validation_batch(client):
    payload = {"texts": ["a"] * 100}
    r = client.post(
        "/api/py/embed",
        data=json.dumps(payload),
        content_type="application/json",
    )
    assert r.status_code == 400


def test_embed_ok(client):
    payload = {"texts": ["hello", "world"]}
    r = client.post(
        "/api/py/embed",
        data=json.dumps(payload),
        content_type="application/json",
    )
    assert r.status_code == 200
    body = r.get_json()
    assert "embeddings" in body
    assert len(body["embeddings"]) == 2


def test_recommend_requires_jobs(client):
    r = client.post(
        "/api/py/recommend",
        data=json.dumps({"resume": "java dev", "top_k": 3}),
        content_type="application/json",
    )
    assert r.status_code == 400


def test_recommend_empty_jobs(client):
    r = client.post(
        "/api/py/recommend",
        data=json.dumps({"resume": "java dev", "top_k": 3, "jobs": []}),
        content_type="application/json",
    )
    assert r.status_code == 200
    body = r.get_json()
    assert body["jobs"] == []


def test_recommend_ok(client):
    payload = {
        "resume": "Python backend developer",
        "top_k": 2,
        "jobs": [
            {"id": 1, "title": "Java 开发", "description": "Spring"},
            {"id": 2, "title": "Python 开发", "description": "Django"},
        ],
    }
    r = client.post(
        "/api/py/recommend",
        data=json.dumps(payload),
        content_type="application/json",
    )
    assert r.status_code == 200
    body = r.get_json()
    assert len(body["jobs"]) == 2
    assert "job_id" in body["jobs"][0]
    assert "score" in body["jobs"][0]
    assert body["resume_length"] == len(payload["resume"])


def test_llm_chat_requires_key(client, monkeypatch):
    import app as app_mod

    monkeypatch.setattr(app_mod, "OPENAI_API_KEY", "")
    r = client.post(
        "/api/py/llm/chat",
        data=json.dumps({"messages": [{"role": "user", "content": "hi"}]}),
        content_type="application/json",
    )
    assert r.status_code == 503


def test_llm_chat_validates_messages(client, monkeypatch):
    import app as app_mod

    monkeypatch.setattr(app_mod, "OPENAI_API_KEY", "dummy")
    r = client.post(
        "/api/py/llm/chat",
        data=json.dumps({"messages": []}),
        content_type="application/json",
    )
    assert r.status_code == 400


def test_recommend_rejects_too_many_jobs(client, monkeypatch):
    import app as app_mod

    monkeypatch.setattr(app_mod, "RECOMMEND_MAX_JOBS", 2)
    jobs = [{"id": i, "title": "t", "description": "d"} for i in range(3)]
    r = client.post(
        "/api/py/recommend",
        data=json.dumps({"resume": "x", "top_k": 2, "jobs": jobs}),
        content_type="application/json",
    )
    assert r.status_code == 400
    assert "上限" in r.get_json().get("error", "")
