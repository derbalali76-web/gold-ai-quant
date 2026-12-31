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
    assert s.tick(lambda a: None, force=True)["sent"] == 1 and [t for t in sent if t[0] != "/"] == ["k" * 40]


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


def test_indicator_only_phone_is_woken_once_an_hour(tmp_path, monkeypatch):
    sent = []
    s = PushService(tmp_path, creds_json=CREDS, sender=lambda t, p: (sent.append(t), True)[1], wake_only=True)
    s.register("i" * 40, ["BTC"], [], "ar", every=3600)
    s.register("q" * 40, ["BTC"], [], "ar")
    noon = 1765195200.0
    for k, n in ((0, 2), (1, 1), (2, 1), (3, 1), (4, 2)):
        monkeypatch.setattr(PU.time, "time", lambda k=k: noon + k * 900 + 3)
        assert s.tick(lambda a: None, force=True)["sent"] == n
    assert sent.count("i" * 40) == 2


def test_the_wake_leaves_right_after_the_close_and_many_phones_at_once(tmp_path, monkeypatch):
    assert PushService.next_wake(1765195200.0 + 899) == 1 + PU.WAKE_AFTER_S
    assert PushService.next_wake(1765195200.0 + PU.WAKE_AFTER_S) == 900
    sent = []
    s = PushService(tmp_path, creds_json=CREDS, sender=lambda t, p: (sent.append(t), not t.startswith("x"))[1], wake_only=True)
    for i in range(20):
        s.register(("x" if i == 7 else "p") + f"{i:040d}", ["BTC"], [], "ar")
    monkeypatch.setattr(PU.time, "time", lambda: 1765195203.0)

    class Stop(Exception):
        pass
    naps = []

    def nap(x):
        naps.append(x)
        if len(naps) > 1:
            raise Stop
    try:
        s.wake_loop(sleep=nap)
    except Stop:
        pass
    sent = [t for t in sent if t[0] != "/"]   # without the topics (2026-12-31)
    assert len(sent) == 20 and len(set(sent)) == 20 and len(s.devices()) == 19  # the dead one is forgotten
    assert s.tick(lambda a: None, force=True)["sent"] == 0  # the main loop does not wake them a second time
