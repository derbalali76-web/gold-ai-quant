"""beginner-ideas-0.8 (owner 2026-12-08): every HOURS buy / sell opportunity is recorded — on change, and after a finish."""
import importlib.util
import json
import sys
from datetime import datetime, timedelta, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
spec = importlib.util.spec_from_file_location("ideas08", ROOT / "ledger" / "ideas.py")
I = importlib.util.module_from_spec(spec); sys.modules["ideas08"] = I; spec.loader.exec_module(I)

T0 = datetime(2026, 12, 8, 12, tzinfo=timezone.utc)


def snap(now, price, trend="UP", sup=(69.0,), res=(76.0,)):
    o = {"horizon": "HOURS", "trend": trend, "supports": list(sup), "resistances": list(res)}
    return {"price": price, "as_of": now.strftime("%Y-%m-%dT%H:%M:%SZ"), "mode": "LIVE", "atr_h1": 0.4, "outlooks": [o]}


def hours(lines, mode="cash"):
    return [e for e in lines if e["kind"] == "IDEA" and e["data"]["horizon"] == "HOURS" and e["data"]["mode"] == mode]


def test_unchanged_plan_is_not_recorded_twice(tmp_path):
    lines = []
    I.record({"SOL": snap(T0, 70.0)}, tmp_path, T0, lines)
    n = len(hours(lines))
    t1 = T0 + timedelta(minutes=20)
    I.record({"SOL": snap(t1, 70.05)}, tmp_path, t1, lines)
    assert n == 1 and len(hours(lines)) == 1


def test_a_finished_plan_is_followed_by_a_new_one(tmp_path):
    lines = []
    I.record({"SOL": snap(T0, 70.0)}, tmp_path, T0, lines)
    first = hours(lines)[0]["data"]
    t1 = T0 + timedelta(minutes=40)
    up = first["sell_at"] + 0.01 if first["kind"] == "BUY_NOW" else first["invalid"] - 0.01
    I.record({"SOL": snap(t1, up)}, tmp_path, t1, lines)
    h = hours(lines)
    assert len(h) == 2 and h[1]["data"]["why_new"].startswith("FINISHED_") and h[1]["data"]["replaces"] == hours(lines)[0]["seq"]


def test_a_changed_plan_replaces_the_old_one(tmp_path):
    lines = []
    I.record({"SOL": snap(T0, 70.0)}, tmp_path, T0, lines)
    t1 = T0 + timedelta(minutes=20)
    I.record({"SOL": snap(t1, 70.0, trend="DOWN", sup=(60.0,), res=(71.0,))}, tmp_path, t1, lines)
    h = hours(lines)
    assert h[-1]["data"].get("why_new") in (None, "CHANGED") and (len(h) == 1 or h[-1]["data"]["why_new"] == "CHANGED")


def test_finished_rules():
    buy = {"kind": "BUY_NOW", "sell_at": 101.0, "invalid": 99.0}
    assert I.finished(buy, [["t", 100, 101.2, 99.8, 101]], None) == "TARGET"
    assert I.finished(buy, [["t", 100, 100.5, 98.9, 99]], None) == "STOP"
    assert I.finished(buy, [], 100.2) is None
    dip = {"kind": "WAIT_DIP", "buy_at": 99.5, "sell_at": 100.2, "invalid": 99.0}
    assert I.finished(dip, [["t", 100, 100.3, 99.6, 100]], None) is None              # not filled: nothing ends
    assert I.finished(dip, [["t", 100, 100.1, 99.4, 99.6], ["t", 99.6, 100.3, 99.5, 100]], None) == "TARGET"
    sr = {"kind": "SELL_REBUY", "asset": "SOL", "buy_at": 98.0, "sell_at": 100.0}
    assert I.finished(sr, [["t", 100, 100.2, 97.9, 98]], None) == "TARGET"
    assert I.finished(sr, [["t", 100, 101.6, 99.9, 101]], None) == "STOP"


def test_current_plans_file(tmp_path):
    (tmp_path / "studies").mkdir()
    lines = []
    I.record({"SOL": snap(T0, 70.0)}, tmp_path, T0, lines)
    out = I.write_plans(tmp_path, T0, lines)
    got = json.loads((tmp_path / I.PLANS).read_text())
    assert got == out and "cash" in got["plans"]["SOL"] and got["plans"]["SOL"]["cash"]["seq"] == hours(lines)[0]["seq"]


def test_trend_plan_0_9():
    up = {"up": True, "ma50": 65.0, "day": "2026-12-08"}
    z = [{"price": 69.5, "zone_low": 69.2, "zone_high": 69.8, "tests": 4, "timeframes": ["H1", "H4"]},
         {"price": 67.9, "zone_low": 67.6, "zone_high": 68.0, "tests": 3, "timeframes": ["H1", "M15"]},
         {"price": 69.0, "zone_low": 68.9, "zone_high": 69.1, "tests": 1, "timeframes": ["M15"]}]
    c = I.trend_plan("SOL", False, 70.0, z, up)
    assert c["kind"] == "WAIT_DIP" and c["buy_at"] == 69.8 and c["buy2_at"] == 68.0 and abs(c["sell_at"] - 69.8 * 1.0065) < 1e-6
    assert c["invalid"] is None and c["market"] == "UP" and c["rule"] == "TREND-0.9"
    assert I.trend_plan("SOL", False, 70.0, z, dict(up, up=False))["kind"] == "WAIT"
    assert I.trend_plan("SOL", True, 70.0, z, up)["kind"] == "HOLD_SELL_ABOVE"
    s = I.trend_plan("SOL", True, 70.0, z, dict(up, up=False))
    assert s["kind"] == "SELL_REBUY" and s["buy_at"] is None and s["up_level"] == 65.0
    g = I.trend_plan("XAU", False, 3800.0, [{"price": 3780, "zone_low": 3775, "zone_high": 3785, "tests": 3,
                                              "timeframes": ["H1", "H4"]}], up)
    assert g["buy2_at"] == 3760.0 and g["sell_at"] == 3800.0
    assert I.trend_plan("SOL", False, 70.0, z, None)["kind"] == "NONE"


def test_market_change_replaces_the_plan():
    old = {"kind": "WAIT", "market": "UP", "rule": "TREND-0.9"}
    assert I.changed(old, {"kind": "WAIT", "market": "DOWN", "rule": "TREND-0.9"}, 1.0)
    assert not I.changed(old, dict(old), 1.0)


def test_signal_plan_1_0():
    m = {"up": False, "ma50": 80.0}
    sup = [{"price": 69.5, "zone_low": 69.2, "zone_high": 69.8, "tests": 4, "timeframes": ["H1", "H4"]}]
    res = [{"price": 71.0, "zone_low": 70.8, "zone_high": 71.2, "tests": 3, "timeframes": ["H1", "M15"]},
           {"price": 70.5, "zone_low": 70.4, "zone_high": 70.6, "tests": 1, "timeframes": ["M15"]}]
    b = I.signal_plan("SOL", False, 70.0, sup, res, 0.4, m)
    assert b["kind"] == "WAIT_DIP" and b["buy_at"] == 69.8 and abs(b["invalid"] - 69.0) < 1e-9 and b["tested"] == 61.0
    assert b["market"] == "DOWN" and b["rule"] == "SIGNAL-1.0" and b["side"] == "BUY"
    s = I.signal_plan("SOL", True, 70.0, sup, res, 0.4, m)
    assert s["kind"] == "SELL_REBUY" and s["sell_at"] == 70.8 and abs(s["buy_at"] - 70.8 * 0.9935) < 1e-6
    assert abs(s["invalid"] - 71.4) < 1e-9 and s["tested"] == 67.0
    assert I.signal_plan("SOL", True, 70.0, sup, [], 0.4, m)["kind"] == "HOLD_SELL_ABOVE"
    assert I.signal_plan("XRP", False, 70.0, sup, res, 0.4, m)["tested"] == 56.2


def test_signal_sell_finishes_only_after_the_sale():
    d = {"kind": "SELL_REBUY", "rule": "SIGNAL-1.0", "sell_at": 100.0, "buy_at": 99.35, "invalid": 100.6}
    assert I.finished(d, [["t", 99.5, 99.8, 99.0, 99.2]], None) is None          # never sold: nothing ends
    assert I.finished(d, [["t", 99.5, 100.1, 99.6, 99.9], ["t", 99.9, 99.9, 99.3, 99.4]], None) == "TARGET"
    assert I.finished(d, [["t", 99.5, 100.1, 99.6, 99.9], ["t", 99.9, 100.7, 99.8, 100.5]], None) == "STOP"


def test_view_plan_1_1_one_forecast_for_both_modes():
    """1.1 (owner «تناغم بين املك اصل واملك سيولة»): cash and holder get the same forecast and the same level."""
    m = {"up": False, "ma50": 80.0}
    sup = [{"price": 69.1, "zone_low": 68.8, "zone_high": 69.4, "tests": 4, "timeframes": ["H1", "H4"]}]
    res = [{"price": 71.0, "zone_low": 70.8, "zone_high": 71.2, "tests": 3, "timeframes": ["H1", "M15"]}]
    c = I.view_plan("SOL", False, 70.0, sup, res, 0.4, m, touch={})
    h = I.view_plan("SOL", True, 70.0, sup, res, 0.4, m, touch={})
    assert c["forecast"] == h["forecast"] == "DOWN" and c["level"] == h["level"] == 69.4 and c["other"] == h["other"] == 70.8
    assert c["kind"] == "WAIT_DIP" and c["buy_at"] == 69.4 and h["kind"] == "SELL_REBUY" and h["buy_at"] == 69.4
    assert c["bounce"] == 64.0 and c["rule"] == "VIEW-1.1" and c["reach"] == 0.637 and c["strength"] == "STRONG"
    # nearer the resistance: UP for both
    c = I.view_plan("SOL", False, 70.25, sup, res, 0.4, m, touch={})
    h = I.view_plan("SOL", True, 70.25, sup, res, 0.4, m, touch={})
    assert c["forecast"] == h["forecast"] == "UP" and c["kind"] == "BUY_NOW" and h["kind"] == "HOLD_SELL_ABOVE"
    assert c["sell_at"] == h["sell_at"] == c["level"] == 70.8 and c["bounce"] == 63.8
    # nearly equal distances: the daily market decides
    assert I.view_plan("SOL", False, 70.1, sup, res, 0.4, m, touch={})["forecast"] == "DOWN"
    assert I.view_plan("SOL", False, 70.1, sup, res, 0.4, {"up": True}, touch={})["forecast"] == "UP"
    assert I.view_plan("SOL", True, 70.0, [], [], 0.4, m, touch={})["kind"] == "HOLD_SELL_ABOVE"


def test_view_skips_levels_nearer_than_the_gap():
    """owner 2026-12-09 «السعر في 3781 وهو يقول بع الان سينزل الى 3776؟ الفارق 5 دولار فقط»."""
    z = lambda lo, hi: {"price": (lo + hi) / 2, "zone_low": lo, "zone_high": hi, "tests": 4, "timeframes": ["H1", "H4"]}  # noqa: E731
    p = I.view_plan("XAU", True, 3781.0, [z(3772.0, 3776.15), z(3750.0, 3755.0)], [z(3815.0, 3819.0)], 6.0, {"up": False}, touch={})
    assert p["level"] == 3755.0 and p["forecast"] == "DOWN"          # 3776 is only 5 USD away: the next one
    p = I.view_plan("XAU", False, 3781.0, [z(3772.0, 3776.15)], [z(3782.0, 3786.0)], 6.0, {"up": False}, touch={})
    assert p["kind"] == "WAIT" and p.get("level") is None             # nothing far enough: no forecast


def test_view_finishes_on_the_level_or_the_other():
    d = {"kind": "WAIT_DIP", "rule": "VIEW-1.1", "forecast": "DOWN", "level": 69.8, "other": 70.8, "buy_at": 69.8}
    assert I.finished(d, [["t", 70, 70.5, 69.9, 70.1]], None) is None
    assert I.finished(d, [["t", 70, 70.2, 69.7, 69.9]], None) == "TARGET"
    assert I.finished(d, [["t", 70, 70.9, 69.9, 70.5]], None) == "STOP"
    u = dict(d, forecast="UP", level=70.8, other=69.8)
    assert I.finished(u, [["t", 70, 70.9, 69.9, 70.5]], None) == "TARGET"
    old = {"kind": "SELL_REBUY", "rule": "VIEW-1.1", "forecast": "DOWN", "level": 69.8, "other": 70.8, "sell_at": 70.0, "price": 70}
    assert not I.changed(old, dict(old, sell_at=70.2), 0.4)            # the price moved, the forecast did not
    assert I.changed(old, dict(old, forecast="UP"), 0.4)


def test_week_month_follow_the_forecast(tmp_path):
    """1.1 (owner «في الشهر والاسبوع لا يظهر كالساعات»): WEEK / MONTH = the same single forecast, re-recorded on change."""
    sys.path.insert(0, str(ROOT / "ledger"))
    import market as MK
    (tmp_path / MK.STATE).parent.mkdir(parents=True, exist_ok=True)
    (tmp_path / MK.STATE).write_text(json.dumps({"assets": {"SOL": {"up": False, "ma50": 80.0}}}))
    z = lambda lo, hi, t: {"price": (lo + hi) / 2, "zone_low": lo, "zone_high": hi, "tests": t, "timeframes": ["D1"]}  # noqa: E731

    def s_(now, price, sup, res):
        o = [{"horizon": h, "trend": "DOWN", "supports": [], "resistances": [], "support_zones": sup,
              "resistance_zones": res} for h in ("HOURS", "WEEK", "MONTH")]
        return {"price": price, "as_of": now.strftime("%Y-%m-%dT%H:%M:%SZ"), "mode": "LIVE", "atr_h1": 0.4, "outlooks": o}
    lines = []
    I.record({"SOL": s_(T0, 70.0, [z(66.0, 67.0, 4)], [z(75.0, 76.0, 3)])}, tmp_path, T0, lines)
    wk = [e["data"] for e in lines if e["kind"] == "IDEA" and e["data"]["horizon"] == "WEEK"]
    assert {d["mode"] for d in wk} == {"cash", "holder"} and all(d["rule"] == "VIEW-1.1" for d in wk)
    assert all(d["forecast"] == "DOWN" and d["level"] == 67.0 and d["bounce"] == 52.3 and d["strength"] == "STRONG" for d in wk)
    mo = [e["data"] for e in lines if e["kind"] == "IDEA" and e["data"]["horizon"] == "MONTH"]
    assert all(d["reach"] == 0.694 and d["bounce"] == 30.8 for d in mo)
    n = len(lines)
    t1 = T0 + timedelta(minutes=20)
    I.record({"SOL": s_(t1, 70.1, [z(66.0, 67.0, 4)], [z(75.0, 76.0, 3)])}, tmp_path, t1, lines)
    assert len(lines) == n                                            # nothing changed: nothing recorded
    t2 = T0 + timedelta(days=1)   # 2026-12-11: WEEK / MONTH are re-decided at the next day's first run
    I.record({"SOL": s_(t2, 73.5, [z(66.0, 67.0, 4)], [z(75.0, 76.0, 3)])}, tmp_path, t2, lines)
    wk2 = [e["data"] for e in lines[n:] if e["kind"] == "IDEA" and e["data"]["horizon"] == "WEEK"]
    assert wk2 and all(d["forecast"] == "UP" and d["level"] == 75.0 for d in wk2)
    plans = I.write_plans(tmp_path, t2, lines)["plans"]["SOL"]
    assert plans["WEEK|cash"]["forecast"] == plans["WEEK|holder"]["forecast"] == "UP" and "MONTH|cash" in plans


def test_view_1_2_any_strength_with_its_strength():
    """1.2 (owner «لا اشترط ان يكون الدعم قويا»): the nearest level of any strength, its strength and tested bounce."""
    weak = [{"price": 69.1, "zone_low": 68.8, "zone_high": 69.4, "tests": 1, "timeframes": ["H1"]}]
    mid = [{"price": 69.1, "zone_low": 68.8, "zone_high": 69.4, "tests": 3, "timeframes": ["H1"]}]
    far = [{"price": 75.0, "zone_low": 74.8, "zone_high": 75.2, "tests": 1, "timeframes": ["H1"]}]   # 2026-12-11: both sides
    p = I.view_plan("SOL", False, 70.0, weak, far, 0.4, {"up": False}, touch={})
    assert p["level"] == 69.4 and p["strength"] == "WEAK" and p["bounce"] == 45.5 and p["reach"] == 0.614
    p = I.view_plan("XRP", False, 70.0, mid, far, 0.4, {"up": False}, touch={})
    assert p["strength"] == "MEDIUM" and p["bounce"] == 46.2
    assert I.level_strength({"tests": 2}, days=True) == "MEDIUM"


def test_view_strength_change_is_a_new_forecast():
    old = {"kind": "WAIT_DIP", "rule": "VIEW-1.1", "forecast": "DOWN", "level": 69.8, "other": 70.8}
    assert I.changed(old, dict(old, strength="WEAK"), 0.4)      # a 1.1 plan without a strength is re-recorded once
    assert not I.changed(dict(old, strength="WEAK"), dict(old, strength="WEAK"), 0.4)


def test_view_one_side_only_is_no_forecast():
    """owner 2026-12-11 («لا يوجد دعم فرجح الصعود؟؟»): only a resistance (lows) / only a support (highs) is no forecast."""
    res = [{"price": 71.0, "zone_low": 70.8, "zone_high": 71.2, "tests": 3, "timeframes": ["H1", "M15"]}]
    c = I.view_plan("SOL", False, 70.0, [], res, 0.4, {"up": False}, touch={})
    h = I.view_plan("SOL", True, 70.0, [], res, 0.4, {"up": False}, touch={})
    assert c.get("forecast") is None and h.get("forecast") is None and c["edge"] == h["edge"] == "LOW"
    assert c["kind"] == "WAIT" and h["kind"] == "HOLD_SELL_ABOVE" and c["buy_at"] is None
    sup = [{"price": 69.0, "zone_low": 68.8, "zone_high": 69.2, "tests": 3, "timeframes": ["H1", "M15"]}]
    assert I.view_plan("SOL", False, 70.0, sup, [], 0.4, {"up": True}, touch={})["edge"] == "HIGH"
    old = {"kind": "WAIT", "rule": "VIEW-1.1", "forecast": "UP", "level": 70.8}
    assert I.changed(old, {"kind": "WAIT", "rule": "VIEW-1.1", "forecast": None, "edge": "LOW"}, 0.4)


def test_blocked_analysis_is_paused_not_no_level(tmp_path):
    """owner 2026-12-10: the server's data gate blocked gold; the app said «لا يوجد مستوى قريب» — it is «paused»."""
    lines = []
    s = dict(snap(T0, 70.0), health="FAIL", action="UNAVAILABLE", health_fail=["outliers/M15=3"])
    assert I.record({"SOL": s}, tmp_path, T0, lines) == 0
    (tmp_path / "studies").mkdir(exist_ok=True)
    out = I.write_plans(tmp_path, T0, lines)
    assert "SOL" in out["paused"] and "outliers" in out["paused"]["SOL"]


def test_no_price_is_paused_too(tmp_path):
    lines = []
    s = dict(snap(T0, 70.0)); s["price"] = None
    I.record({"SOL": s}, tmp_path, T0, lines)
    (tmp_path / "studies").mkdir(exist_ok=True)
    assert I.write_plans(tmp_path, T0, lines)["paused"].get("SOL") == "no price"


def test_week_and_month_are_decided_once_a_day(tmp_path):
    """owner 2026-12-11 «نعم»: WEEK / MONTH were tested once a day; the later runs of the day keep the day's decision."""
    sys.path.insert(0, str(ROOT / "ledger"))
    import market as MK
    (tmp_path / MK.STATE).parent.mkdir(parents=True, exist_ok=True)
    (tmp_path / MK.STATE).write_text(json.dumps({"assets": {"SOL": {"up": False, "ma50": 80.0}}}))
    z = lambda lo, hi, t: {"price": (lo + hi) / 2, "zone_low": lo, "zone_high": hi, "tests": t, "timeframes": ["D1"]}  # noqa: E731

    def s_(now, price):
        o = [{"horizon": h, "trend": "DOWN", "supports": [], "resistances": [], "support_zones": [z(66.0, 67.0, 4)],
              "resistance_zones": [z(75.0, 76.0, 3)]} for h in ("HOURS", "WEEK", "MONTH")]
        return {"price": price, "as_of": now.strftime("%Y-%m-%dT%H:%M:%SZ"), "mode": "LIVE", "atr_h1": 0.4, "outlooks": o}
    lines = []
    I.record({"SOL": s_(T0, 70.0)}, tmp_path, T0, lines)
    assert all(e["data"]["forecast"] == "DOWN" for e in lines if e["kind"] == "IDEA" and e["data"]["horizon"] == "WEEK")
    n = len(lines)
    t1 = T0 + timedelta(hours=3)          # same day: the price is now nearer the resistance
    I.record({"SOL": s_(t1, 73.5)}, tmp_path, t1, lines)
    assert not [e for e in lines[n:] if e["kind"] == "IDEA" and e["data"]["horizon"] in ("WEEK", "MONTH")]
    t2 = T0.replace(hour=0, minute=5) + timedelta(days=1)   # the next day's first run decides again
    I.record({"SOL": s_(t2, 73.5)}, tmp_path, t2, lines)
    assert [e for e in lines[n:] if e["kind"] == "IDEA" and e["data"]["horizon"] == "WEEK" and e["data"]["forecast"] == "UP"]


def test_grades_where_the_holdout_confirmed_them():
    """grades-0.1 + confirmation (owner 2026-12-11): A = the other level ≥ 2× farther, every frame; WEEK C = not clear & weak."""
    z = lambda lo, hi, t: {"price": (lo + hi) / 2, "zone_low": lo, "zone_high": hi, "tests": t, "timeframes": ["D1"]}  # noqa: E731
    clear = ([z(68.0, 69.0, 4)], [z(80.0, 81.0, 4)])     # support 1.0 away, resistance 10 away
    tight = ([z(66.0, 67.0, 1)], [z(74.0, 75.0, 1)])     # 3.0 and 4.0 away, weak
    for h, pct in (("MONTH", 74), ("WEEK", 79)):
        g = I.view_plan("SOL", False, 70.0, *clear, 0.4, {"up": False}, horizon=h)
        assert g["grade"] == "A" and g["grade_pct"] == pct
    hz = [{"price": 69.2, "zone_low": 68.6, "zone_high": 68.8, "tests": 3, "timeframes": ["H1", "M15"]}]
    far = [{"price": 75.0, "zone_low": 74.8, "zone_high": 75.2, "tests": 3, "timeframes": ["H1", "M15"]}]
    assert I.view_plan("SOL", False, 70.0, hz, far, 0.4, {"up": False}, touch={})["grade"] == "A"
    w = I.view_plan("SOL", False, 70.0, *tight, 0.4, {"up": False}, horizon="WEEK")
    assert w["grade"] == "C" and w["grade_pct"] == 51
    assert I.view_plan("SOL", False, 70.0, *tight, 0.4, {"up": False}, horizon="MONTH")["grade"] is None
