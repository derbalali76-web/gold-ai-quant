"""Owner 2026-12-05: the server only wakes the phones; every notification is computed on the phone."""
import json

from goldquant import push as PU
from goldquant.push import PushService

CREDS = json.dumps({"project_id": "ai-quant-test"})


def test_wake_only_sends_one_check_per_quarter_hour_and_never_looks_at_prices(tmp_path, monkeypatch):
    sent = []
    s = PushService(tmp_path, creds_json=CREDS, sender=lambda t, p: (sent.append((t, p["message"]["data"])), True)[1],
                    wake_only=True)
    s.register("a" * 40, ["BTC"], [], "ar")
    s.register("b" * 40, ["XAU"], [], "ar")
    s.register("c" * 40, [], [], "ar")  # follows nothing: never woken

    def boom(a):
        raise AssertionError("no decision may be computed in wake-only mode")
    monday = 1765195200.0 + 10  # 2025-12-08 12:00:10 UTC (a Monday)
    monkeypatch.setattr(PU.time, "time", lambda: monday)
    r = s.tick(boom, force=True)
    assert r["mode"] == "wake" and r["sent"] == 2 and {d["type"] for _, d in sent} == {"check"}
    assert all(set(d) == {"type"} for _, d in sent)  # no price, level or asset in the message
    assert s.tick(boom, force=True)["sent"] == 0  # same quarter hour: nothing again
    monkeypatch.setattr(PU.time, "time", lambda: monday + 900)
    assert s.tick(boom, force=True)["sent"] == 2  # next quarter hour


def test_gold_only_phone_not_woken_on_weekend(tmp_path, monkeypatch):
    sent = []
    s = PushService(tmp_path, creds_json=CREDS, sender=lambda t, p: (sent.append(t), True)[1], wake_only=True)
    s.register("g" * 40, ["XAU"], [], "ar")
    s.register("k" * 40, ["BTC", "XAU"], [], "ar")
    saturday = 1765195200.0 - 2 * 86400  # 2025-12-06 12:00 UTC
    monkeypatch.setattr(PU.time, "time", lambda: saturday)
    assert s.tick(lambda a: None, force=True)["sent"] == 1 and sent == ["k" * 40]


def test_dead_token_is_forgotten(tmp_path):
    s = PushService(tmp_path, creds_json=CREDS, sender=lambda t, p: False, wake_only=True)
    s.register("d" * 40, ["SOL"], [], "ar")
    s.tick(lambda a: None, force=True)
    assert s.devices() == []


def test_production_default_is_wake_only(tmp_path, monkeypatch):
    monkeypatch.delenv("PUSH_WAKE_ONLY", raising=False)
    assert PushService(tmp_path, creds_json="").wake_only is True
    monkeypatch.setenv("PUSH_WAKE_ONLY", "0")
    assert PushService(tmp_path / "x", creds_json="").wake_only is False
