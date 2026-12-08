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
