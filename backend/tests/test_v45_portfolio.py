"""paper-portfolio-0.1: the virtual 1000 USD per asset trading the app's hours ideas."""
import importlib.util
import json
import sys
from datetime import datetime, timedelta, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "ledger"))
spec = importlib.util.spec_from_file_location("portfolio01", ROOT / "ledger" / "portfolio.py")
P = importlib.util.module_from_spec(spec); sys.modules["portfolio01"] = P; spec.loader.exec_module(P)
import ideas as I  # noqa: E402

T0 = datetime(2026, 12, 2, 0, tzinfo=timezone.utc)


def ts(h):
    return (T0 + timedelta(hours=h)).strftime("%Y-%m-%dT%H:%M:%SZ")


def setup(tmp, bars, ideas, asset="SOL"):
    (tmp / "studies").mkdir()
    for a in I.ASSETS:
        (tmp / I.BARS[a]).write_text(json.dumps(bars if a == asset else []))
    lines = []
    for h, d in ideas:
        I._append(tmp / P.IDEAS, lines, "IDEA", {"asset": asset, "horizon": "HOURS", "mode": "cash",
                                                 "version": "beginner-ideas-0.5", "expires": ts(h + 24), **d}, T0 + timedelta(hours=h))
    # the file's recorded_at must be the idea time
    out = [json.loads(x) for x in (tmp / P.IDEAS).read_text().splitlines()]
    return out


def run(tmp, upto):
    return P.apply(str(tmp), T0 + timedelta(hours=upto))


def bar(h, o, hi, lo, c):
    return [ts(h), o, hi, lo, c]


def events(tmp):
    return [(e["kind"], e["data"].get("why")) for e in I._load(tmp / P.FILE)]


def test_no_backfill_then_buy_now_half_and_trail(tmp_path):
    bars = [bar(0, 100, 100, 100, 100)]
    setup(tmp_path, bars, [(1, {"kind": "BUY_NOW", "price": 100, "sell_at": 100.65, "invalid": 98.0})])
    run(tmp_path, 1)                                   # first run: starts here, nothing traded
    assert P._load(tmp_path / P.FILE) == []
    bars += [bar(1, 100, 100.2, 99.9, 100.1), bar(2, 100.1, 101.5, 100.0, 101.4), bar(3, 101.4, 102.0, 100.9, 101.0)]
    (tmp_path / I.BARS["SOL"]).write_text(json.dumps(bars))
    st = run(tmp_path, 4)
    ev = events(tmp_path)
    assert ev[0][0] == "BUY" and ("SELL", "HALF") in ev and ("SELL", "TRAIL") in ev and ev[-1][0] == "CLOSED"
    # trail = peak 102.0 × 0.99 = 100.98 → second half sold at 100.98
    sells = [e["data"] for e in I._load(tmp_path / P.FILE) if e["kind"] == "SELL"]
    assert abs(sells[0]["price"] - 100.65) < 1e-9 and abs(sells[1]["price"] - 100.98) < 1e-9
    assert st["assets"]["SOL"]["trades"] == 1 and st["assets"]["SOL"]["equity"] > 1000


def test_dip_fill_and_stop_loss_then_rebuy(tmp_path):
    bars = [bar(0, 100, 100, 100, 100)]
    setup(tmp_path, bars, [(0, {"kind": "WAIT_DIP", "buy_at": 99.0, "sell_at": 99.64, "invalid": 98.0}),
                           (3, {"kind": "WAIT_DIP", "buy_at": 96.0, "sell_at": 96.62, "invalid": 95.0})])
    run(tmp_path, 1)
    bars += [bar(1, 99.8, 99.9, 98.9, 99.2),           # dip filled at 99.0
             bar(2, 99.2, 99.3, 97.5, 97.8),           # cancel 98.0 broken → STOP at 98.0
             bar(3, 97.8, 97.9, 95.9, 96.5),           # next idea (h3) at 96.0 → re-buy
             bar(4, 96.5, 96.7, 96.3, 96.6)]
    (tmp_path / I.BARS["SOL"]).write_text(json.dumps(bars))
    st = run(tmp_path, 5)
    ev = events(tmp_path)
    assert ev[:4] == [("BUY", None), ("SELL", "STOP"), ("CLOSED", "STOP"), ("BUY", None)]
    closed = [e["data"] for e in I._load(tmp_path / P.FILE) if e["kind"] == "CLOSED"][0]
    assert closed["pnl_usd"] < 0
    assert st["assets"]["SOL"]["open"]["entry"] == 96.0
    assert st["total"]["trades"] == 1 and st["total"]["win_rate"] == 0.0


def test_same_bar_stop_and_target_counts_as_stop(tmp_path):
    bars = [bar(0, 100, 100, 100, 100)]
    setup(tmp_path, bars, [(1, {"kind": "BUY_NOW", "price": 100, "sell_at": 100.65, "invalid": 98.0})])
    run(tmp_path, 1)
    bars += [bar(1, 100, 100.1, 99.9, 100), bar(2, 100, 101, 97, 100)]
    (tmp_path / I.BARS["SOL"]).write_text(json.dumps(bars))
    run(tmp_path, 3)
    assert ("SELL", "STOP") in events(tmp_path) and ("SELL", "HALF") not in events(tmp_path)


def test_fees_and_gold_units():
    u = P.buy_units("XAU", 1000.0, 3600.0)
    assert abs(u * 3600 + P.fee("XAU", 3600, u) - 1000) < 1e-9
    u = P.buy_units("BTC", 1000.0, 90000.0)
    assert abs(u * 90000 + P.fee("BTC", 90000, u) - 1000) < 1e-9


def test_old_versions_and_other_modes_ignored(tmp_path):
    bars = [bar(0, 100, 100, 100, 100)]
    setup(tmp_path, bars, [(1, {"kind": "BUY_NOW", "price": 100, "sell_at": 100.65, "invalid": 98.0, "version": "beginner-ideas-0.4"})])
    run(tmp_path, 1)
    bars += [bar(1, 100, 100.2, 99.9, 100.1)]
    (tmp_path / I.BARS["SOL"]).write_text(json.dumps(bars))
    run(tmp_path, 2)
    assert events(tmp_path) == []


def test_history_per_asset_with_exit_prices(tmp_path):
    bars = [bar(0, 100, 100, 100, 100)]
    setup(tmp_path, bars, [(1, {"kind": "BUY_NOW", "price": 100, "sell_at": 100.65, "invalid": 98.0})])
    run(tmp_path, 1)
    bars += [bar(1, 100, 100.2, 99.9, 100.1), bar(2, 100.1, 101.5, 100.0, 101.4), bar(3, 101.4, 102.0, 100.9, 101.0)]
    (tmp_path / I.BARS["SOL"]).write_text(json.dumps(bars))
    st = run(tmp_path, 4)
    h = st["assets"]["SOL"]["history"]
    assert len(h) == 1 and h[0]["entry"] == 100 and abs(h[0]["exit"] - 100.98) < 1e-9 and abs(h[0]["half_at"] - 100.65) < 1e-9
    assert st["assets"]["SOL"]["since"] == "2026-12-02" and st["assets"]["DOGE"]["history"] == []


def test_asset_added_later_starts_fresh(tmp_path):
    bars = [bar(0, 100, 100, 100, 100)]
    setup(tmp_path, bars, [(0, {"kind": "WAIT_DIP", "buy_at": 50.0, "sell_at": 50.3, "invalid": 49.0})])
    run(tmp_path, 1)
    sp = tmp_path / P.STATE
    s = json.loads(sp.read_text()); s.pop("DOGE"); sp.write_text(json.dumps(s))   # an old state without DOGE
    st = run(tmp_path, 2)
    assert st["assets"]["DOGE"]["equity"] == 1000.0 and "DOGE" in json.loads(sp.read_text())
