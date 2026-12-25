"""2026-12-24 (owner «نعم ابدأ به الان»): Play Integrity on the account check (build-gated) and the paid market note."""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import pytest  # noqa: E402
from fastapi.testclient import TestClient  # noqa: E402
from goldquant import account as ACC  # noqa: E402
from goldquant import api  # noqa: E402

USERS = {"tok-a": {"uid": "ua", "email": "a@x.com"}, "tok-o": {"uid": "uo", "email": "derbalali76@gmail.com"}}


@pytest.fixture
def client(monkeypatch):
    monkeypatch.delenv("GOLDQUANT_INTEGRITY", raising=False)
    monkeypatch.setenv("GOLDQUANT_MIN_BUILD", "629")   # these cases are about a low minimum; the raised one is tested below
    monkeypatch.setattr(ACC, "verify_id_token", lambda t, p: dict(USERS[t]) if t in USERS else (_ for _ in ()).throw(ValueError()))
    seen = {}
    monkeypatch.setattr(ACC, "integrity_ok", lambda t, n: (t == "good", "ok" if t == "good" else "app"))
    return TestClient(api.create_app(":memory:")), seen


def st(c, tok, **kw):
    return c.post("/account/status", json=dict(id_token=tok, android_id="p1", **kw))


def test_old_build_without_field_passes_while_minimum_is_low(client):
    c, _ = client
    assert st(c, "tok-a").status_code == 200


def test_new_build_needs_a_genuine_token(client):
    c, _ = client
    assert st(c, "tok-a", build=api.INTEGRITY_FROM_BUILD).status_code == 403
    assert st(c, "tok-a", build=api.INTEGRITY_FROM_BUILD, integrity_token="bad", nonce="n").status_code == 403
    assert st(c, "tok-a", build=api.INTEGRITY_FROM_BUILD, integrity_token="good", nonce="n").status_code == 200


def test_raised_minimum_closes_old_and_fake_low_builds(client, monkeypatch):
    c, _ = client
    monkeypatch.setenv("GOLDQUANT_MIN_BUILD", str(api.INTEGRITY_FROM_BUILD))
    assert st(c, "tok-a", build=630).status_code == 426                # a lower number sent on purpose
    assert st(c, "tok-a").status_code == 403                           # no build field, no token
    assert st(c, "tok-a", integrity_token="good", nonce="n").status_code == 200


def test_owner_is_never_blocked_by_integrity(client):
    c, _ = client
    assert st(c, "tok-o", build=api.INTEGRITY_FROM_BUILD).status_code == 200


def test_off_switch(client, monkeypatch):
    c, _ = client
    monkeypatch.setenv("GOLDQUANT_INTEGRITY", "off")
    assert st(c, "tok-a", build=api.INTEGRITY_FROM_BUILD).status_code == 200


def test_market_note_gate(client, monkeypatch):
    c, _ = client
    monkeypatch.setattr(api, "MARKET_GATE_FROM", "2000-01-01")
    assert c.get("/market/brief?asset=XAU").status_code == 402
    assert c.get("/market/brief?asset=XAU", headers={"Authorization": "Bearer nope"}).status_code == 402
    st(c, "tok-a")                                                     # the account exists (trial) on p1
    r = c.get("/market/brief?asset=XAU", headers={"Authorization": "Bearer tok-a", "X-AQ-Device": "p1"})
    assert r.status_code == 200
    r = c.get("/market/brief?asset=XAU", headers={"Authorization": "Bearer tok-a", "X-AQ-Device": "p2"})
    assert r.status_code == 402                                        # another phone


def test_google_outage_does_not_lock_out(client, monkeypatch):
    c, _ = client
    def boom(t, n): raise RuntimeError("api off")
    monkeypatch.setattr(ACC, "integrity_ok", boom)
    assert st(c, "tok-a", build=api.INTEGRITY_FROM_BUILD, integrity_token="x", nonce="n").status_code == 200
