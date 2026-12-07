"""Owner 2026-12-05: «كلما ظهرت فرصة للشراء يوقظ الخادم الهاتف» — a buy-now wakes the phones; nothing else is sent."""
import json
import random
import sys
from pathlib import Path

from goldquant import ideas_rule as R
from goldquant import push as PU
from goldquant.push import PushService

CREDS = json.dumps({"project_id": "ai-quant-test"})
MONDAY = 1765195200.0 + 10  # 2025-12-08 12:00:10 UTC
SATURDAY = MONDAY - 2 * 86400


def _svc(tmp_path, sent):
    return PushService(tmp_path, creds_json=CREDS, wake_only=True,
                       sender=lambda t, p: (sent.append((t, p["message"]["data"])), True)[1])


def test_buy_now_wakes_followers_now_and_after_confirmation(tmp_path, monkeypatch):
    sent = []
    s = _svc(tmp_path, sent)
    s.register("a" * 40, ["BTC"], [], "ar")
    s.register("b" * 40, ["ETH"], [], "ar")
    idea = {"BTC": {"kind": "BUY_NOW"}, "ETH": {"kind": "WAIT_DIP"}}
    t = {"now": MONDAY}
    monkeypatch.setattr(PU.time, "time", lambda: t["now"])
    s.tick(lambda a: None, force=True)  # the quarter-hour wake
    sent.clear()
    t["now"] += 60
    r = s.tick(lambda a: None, force=True, buy_idea=lambda a: idea[a])
    assert r["buy_sent"] == 1 and sent == [("a" * 40, {"type": "check"})]  # only BTC's follower, nothing inside
    t["now"] += 120
    assert s.tick(lambda a: None, force=True, buy_idea=lambda a: idea[a])["buy_sent"] == 0  # same opportunity
    t["now"] = MONDAY + 60 + PU.BUY_CONFIRM_S
    assert s.tick(lambda a: None, force=True, buy_idea=lambda a: idea[a])["buy_sent"] == 1  # confirmation wake
    t["now"] += 60
    assert s.tick(lambda a: None, force=True, buy_idea=lambda a: idea[a])["buy_sent"] == 0
    idea["BTC"] = {"kind": "WAIT"}  # gone ...
    t["now"] += 60
    s.tick(lambda a: None, force=True, buy_idea=lambda a: idea[a])
    idea["BTC"] = {"kind": "BUY_NOW"}  # ... and a new one: woken again
    t["now"] += 60
    assert s.tick(lambda a: None, force=True, buy_idea=lambda a: idea[a])["buy_sent"] == 1


def test_daily_cap_and_failing_rule(tmp_path, monkeypatch):
    sent = []
    s = _svc(tmp_path, sent)
    s.register("a" * 40, ["SOL", "XRP"], [], "ar")
    t = {"now": MONDAY}
    monkeypatch.setattr(PU.time, "time", lambda: t["now"])
    on = {"v": True}

    def rule(a):
        if a == "XRP":
            raise RuntimeError("feed down")
        return {"kind": "BUY_NOW" if on["v"] else "WAIT"}
    n = 0
    for _ in range(30):  # flickering opportunity
        t["now"] += 50
        n += s.tick(lambda a: None, force=True, buy_idea=rule).get("buy_sent", 0)
        on["v"] = not on["v"]
    assert n == PU.BUY_WAKES_PER_DAY


def test_gold_buy_never_checked_on_the_server(tmp_path, monkeypatch):  # 2026-12-07: gold only on the phone
    sent = []
    s = _svc(tmp_path, sent)
    s.register("g" * 40, ["XAU"], [], "ar")
    monkeypatch.setattr(PU.time, "time", lambda: MONDAY)
    asked = []
    s.tick(lambda a: None, force=True, buy_idea=lambda a: (asked.append(a), {"kind": "BUY_NOW"})[1])
    assert asked == [] and all(p == {"type": "check"} for _, p in sent)  # only the quarter-hour wake


def test_rule_is_the_ledger_copy():
    sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "ledger"))
    import ideas as L
    rnd = random.Random(7)
    for _ in range(3000):
        p = rnd.uniform(50, 150)
        sup = sorted(rnd.uniform(40, 160) for _ in range(rnd.randint(0, 2)))
        res = sorted(rnd.uniform(40, 160) for _ in range(rnd.randint(0, 2)))
        zones = [{"price": x, "zone_low": x - rnd.uniform(0, 2), "zone_high": x + rnd.uniform(0, 2),
                  "tests": rnd.randint(0, 5), "timeframes": ["H1", "H4"][:rnd.randint(1, 2)]} for x in sup]
        args = (rnd.choice(["UP", "DOWN", "SIDEWAYS", "NEUTRAL", None]), p, sup, res, False,
                rnd.choice(["XAU", "BTC", "ETH", "DOGE"]), rnd.choice([None, rnd.uniform(0.1, 3)]),
                rnd.choice(["UP", "DOWN", None]), rnd.choice([None, rnd.random()]), rnd.choice([None, zones]))
        assert R.decide(*args) == L.decide(*args)


def test_cash_hours_idea_reads_the_public_snapshot():
    snap = {"price": 100.0, "atr_h1": 1.0, "buy_pressure_4h": 0.6,
            "outlooks": [{"horizon": "WEEK", "trend": "DOWN", "supports": [90], "resistances": [120]},
                         {"horizon": "HOURS", "trend": "UP", "supports": [95], "resistances": [110]}]}
    assert R.cash_hours_idea("ETH", snap)["kind"] == "BUY_NOW"
    btc = {"outlooks": [{"horizon": "HOURS", "trend": "DOWN"}]}
    assert R.cash_hours_idea("ETH", snap, btc)["kind"] == "WAIT_DIP"  # BTC filter, as in the app
    assert R.cash_hours_idea("ETH", dict(snap, market_closed=True)) is None
