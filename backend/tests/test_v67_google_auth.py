"""owner 2026-12-22: a signed-in Google account (Firebase ID token) opens the server like the shared token."""
import time

from fastapi.testclient import TestClient

TOK = "f" * 40


def make(tmp_path, monkeypatch, verify):
    from goldquant import account
    from goldquant.api import Settings, create_app
    monkeypatch.setenv("GOLDQUANT_BG_REFRESH", "0")
    monkeypatch.setenv("GOLDQUANT_TOKEN", "secret-token-123")
    monkeypatch.delenv("FIREBASE_CREDENTIALS", raising=False)
    monkeypatch.setattr(account, "verify_id_claims", verify)
    return TestClient(create_app(str(tmp_path / "g.db"), settings=Settings.from_env(str(tmp_path))))


def test_bearer_id_token_opens_the_server_and_is_cached(tmp_path, monkeypatch):
    calls = []

    def verify(tok, project):
        calls.append(tok)
        if tok != "good":
            raise ValueError("bad")
        return {"sub": "u1", "email": "a@b.c", "email_verified": True, "exp": time.time() + 600}

    c = make(tmp_path, monkeypatch, verify)
    body = {"token": TOK, "assets": [], "alerts": []}
    assert c.post("/push/register", json=body).status_code == 401
    assert c.post("/push/register", json=body, headers={"Authorization": "Bearer bad"}).status_code == 401
    assert c.post("/push/register", json=body, headers={"Authorization": "Bearer good"}).status_code == 200
    assert c.get("/push/status", headers={"Authorization": "Bearer good"}).status_code == 200
    assert calls.count("good") == 1  # verified once, then cached
    assert c.post("/push/register", json=body, headers={"Authorization": "good"}).status_code == 401  # needs Bearer


def test_shared_token_still_works(tmp_path, monkeypatch):
    def verify(tok, project):
        raise AssertionError("not called")

    c = make(tmp_path, monkeypatch, verify)
    h = {"X-Goldquant-Token": "secret-token-123"}
    assert c.post("/push/register", json={"token": TOK, "assets": [], "alerts": []}, headers=h).status_code == 200
