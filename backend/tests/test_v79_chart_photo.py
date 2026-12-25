"""2026-12-25 (owner, mockup «نعم»): «حلّل صورة شارت» — reading, limits, refusals (no network: Gemini is faked)."""
import base64
import json

import pytest
from fastapi.testclient import TestClient

from goldquant import account as ACC
from goldquant import api
from goldquant import chart_photo as CP

IMG = base64.b64encode(b"\xff\xd8\xff" + b"0" * 200).decode()
GOOD = {"is_chart": True, "clarity": "good", "asset": "XAU", "frame": "H1", "axis_low": 3590, "axis_high": 3640,
        "last_price": 3612, "trend": "SIDE", "supports": [{"low": 3598, "high": 3604}],
        "resistances": [{"low": 3636, "high": 3630}], "meaning": "السعر بين منطقتين."}
USERS = {f"t{i}": {"uid": f"u{i}", "email": f"{i}@x.com"} for i in range(4)}


class Resp:
    def __init__(self, out, code):
        self.out, self.status_code = out, code

    def json(self):
        return {"candidates": [{"content": {"parts": [{"text": json.dumps(self.out)}]}}],
                "usageMetadata": {"promptTokenCount": 1500, "candidatesTokenCount": 200}}


@pytest.fixture
def app(monkeypatch):
    g = {"out": GOOD, "code": 200, "sent": []}

    def post(url, headers=None, json=None, timeout=None):
        g["sent"].append(json)
        return Resp(g["out"], g["code"])
    monkeypatch.setenv("GEMINI_API_KEY", "k")
    monkeypatch.setattr("goldquant.market_ai.requests.post", post)
    monkeypatch.setattr(ACC, "verify_id_token",
                        lambda t, p: dict(USERS[t]) if t in USERS else (_ for _ in ()).throw(ValueError()))
    monkeypatch.setattr(ACC, "rate_ok", lambda *a: True)
    monkeypatch.delenv("GOLDQUANT_CHART_DAILY_CAP", raising=False)
    return TestClient(api.create_app(":memory:")), g


def read(c, tok="t0", phone="p0", img=IMG, lang="ar"):
    return c.post("/chart/read", json={"id_token": tok, "android_id": phone, "image": img, "lang": lang})


def test_reading_has_zones_and_no_order(app):
    c, g = app
    r = read(c).json()
    assert r["ok"] and r["asset"] == "XAU" and r["left"] == 2 and r["limit"] == 3
    assert r["resistances"] == [{"low": 3630, "high": 3636}]
    assert not {"entry", "target", "stop"} & set(r)
    sent = g["sent"][0]["contents"][0]["parts"]
    assert sent[0]["inlineData"]["mimeType"] == "image/jpeg" and "Arabic" in sent[1]["text"]


def test_three_a_day_then_limit_without_a_paid_call(app):
    c, g = app
    assert [read(c).json()["left"] for _ in range(3)] == [2, 1, 0]
    n = len(g["sent"])
    r = read(c).json()
    assert not r["ok"] and r["why"] == "LIMIT" and len(g["sent"]) == n


def test_second_account_on_the_same_phone_gets_no_new_quota(app):
    c, _ = app
    for _ in range(3):
        read(c)
    assert read(c, tok="t1").json()["why"] == "LIMIT"
    assert read(c, tok="t2", phone="p9").json()["ok"]


def test_subscriber_has_thirty(app, monkeypatch):
    c, _ = app
    monkeypatch.setattr(ACC, "FREE_EMAILS", {"0@x.com"})
    assert read(c).json()["limit"] == 30


def test_one_a_day_after_the_trial(app, monkeypatch):
    c, _ = app
    monkeypatch.setattr(ACC, "TRIAL_DAYS", 0)
    r = read(c).json()
    assert r["ok"] and r["limit"] == 1 and r["left"] == 0
    assert read(c).json()["why"] == "LIMIT"


def test_unclear_and_not_a_chart_are_not_counted_but_attempts_are_capped(app):
    c, g = app
    g["out"] = dict(GOOD, is_chart=False)
    r = read(c).json()
    assert r["why"] == "NOT_CHART" and r["left"] == 3
    g["out"] = dict(GOOD, clarity="poor")
    assert read(c).json()["why"] == "UNCLEAR"
    why = [read(c).json()["why"] for _ in range(9)]
    assert why[-1] == "TRIES" and len(g["sent"]) == 9


def test_gemini_down_is_said_and_not_counted(app):
    c, g = app
    g["code"] = 503
    r = read(c).json()
    assert r["why"] == "FAILED" and r["left"] == 3


def test_everybody_together_is_capped(app, monkeypatch):
    monkeypatch.setenv("GOLDQUANT_CHART_DAILY_CAP", "1")
    c = TestClient(api.create_app(":memory:"))
    assert read(c).json()["ok"]
    assert read(c, tok="t1", phone="p1").json()["why"] == "BUSY"


def test_refusals(app):
    c, g = app
    assert read(c, tok="bad").status_code == 401
    assert read(c, img=base64.b64encode(b"hello").decode()).status_code == 422
    assert read(c, img="***").status_code == 422
    assert read(c, phone="").status_code == 422
    assert c.post("/chart/read", content=b"[" * 10).status_code == 422
    assert c.post("/chart/read", content=b"x" * (CP.MAX_BODY + 1)).status_code == 413
    read(c)
    assert read(c, phone="other").status_code == 403          # the account belongs to one phone
    assert len(g["sent"]) == 1


def test_quota_and_no_key(app, monkeypatch):
    c, _ = app
    q = c.post("/chart/quota", json={"id_token": "t0", "android_id": "p0"}).json()
    assert q == {"enabled": True, "left": 3, "limit": 3}
    monkeypatch.setenv("GEMINI_API_KEY", "")
    assert read(TestClient(api.create_app(":memory:"))).status_code == 503


def test_clean_drops_numbers_that_do_not_fit_the_picture():
    r = CP.clean(dict(GOOD, supports=[{"low": 36, "high": 37}, {"low": 3620, "high": 3625}, "x", {"low": None, "high": 1}],
                      resistances=[{"low": 3500, "high": 3510}, {"low": 3590, "high": 3640}], frame="H7", asset="EURUSD"))
    assert r["ok"] and r["supports"] == [] and r["resistances"] == [] and r["frame"] is None and r["asset"] is None
    assert CP.clean(dict(GOOD, axis_low=0))["why"] == "UNCLEAR"
    assert CP.clean(dict(GOOD, meaning="Buy now with a stop loss at 3590"))["meaning"] == ""


def test_a_moving_average_is_not_a_zone():
    # the owner's first test, 2026-12-25: SOL daily, EMA 50 at 68.71 came back as a resistance
    r = CP.clean(dict(GOOD, asset="SOL", frame="D1", axis_low=52.48, axis_high=88.14, last_price=60.88,
                      averages=[60.46, 68.71, 85.65], supports=[{"low": 52.97, "high": 53.5}],
                      resistances=[{"low": 62.69, "high": 63.5}, {"low": 68.71, "high": 69.5}]))
    assert r["resistances"] == [{"low": 62.69, "high": 63.5}] and r["supports"] == [{"low": 52.97, "high": 53.5}]
    assert CP.clean(dict(GOOD, averages=None))["ok"]
