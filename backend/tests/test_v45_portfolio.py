"""paper-portfolio-0.2: the virtual 1000 USD per asset — all at the target, stop capped, 24 h limit."""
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


def test_no_backfill_then_buy_now_sells_all_at_target(tmp_path):
    bars = [bar(0, 100, 100, 100, 100)]
    setup(tmp_path, bars, [(1, {"kind": "BUY_NOW", "price": 100, "sell_at": 100.65, "invalid": 98.0})])
    run(tmp_path, 1)                                   # first run: starts here, nothing traded
    assert P._load(tmp_path / P.FILE) == []
    bars += [bar(1, 100, 100.2, 99.9, 100.1), bar(2, 100.1, 101.5, 100.0, 101.4)]
    (tmp_path / I.BARS["SOL"]).write_text(json.dumps(bars))
    st = run(tmp_path, 3)
    ev = events(tmp_path)
    assert ev == [("BUY", None), ("SELL", "TARGET"), ("CLOSED", "TARGET")]
    sells = [e["data"] for e in I._load(tmp_path / P.FILE) if e["kind"] == "SELL"]
    assert abs(sells[0]["price"] - 100.65) < 1e-9
    assert st["assets"]["SOL"]["trades"] == 1 and st["assets"]["SOL"]["equity"] > 1000
    assert st["version"] == "paper-portfolio-0.2"


def test_stop_never_further_than_one_and_half_percent(tmp_path):
    bars = [bar(0, 100, 100, 100, 100)]
    setup(tmp_path, bars, [(1, {"kind": "BUY_NOW", "price": 100, "sell_at": 102.0, "invalid": 90.0})])
    run(tmp_path, 1)
    bars += [bar(1, 100, 100.2, 99.9, 100.1), bar(2, 100.1, 100.2, 97.0, 97.5)]
    (tmp_path / I.BARS["SOL"]).write_text(json.dumps(bars))
    run(tmp_path, 3)
    lines = I._load(tmp_path / P.FILE)
    buy = [e["data"] for e in lines if e["kind"] == "BUY"][0]
    sell = [e["data"] for e in lines if e["kind"] == "SELL"][0]
    assert abs(buy["cancel"] - 98.5) < 1e-9 and buy["idea_cancel"] == 90.0
    assert sell["why"] == "STOP" and abs(sell["price"] - 98.5) < 1e-9


def test_gold_stop_cap_is_25_usd():
    assert P.GOLD_MAX_LOSS == 25.0 and P.MAX_LOSS == 0.015 and not hasattr(P, "MAX_HOURS")


def test_no_time_limit_trade_stays_open(tmp_path):
    bars = [bar(0, 100, 100, 100, 100)]
    setup(tmp_path, bars, [(1, {"kind": "BUY_NOW", "price": 100, "sell_at": 105.0, "invalid": 99.0})])
    run(tmp_path, 1)
    bars += [bar(h, 100, 100.3, 99.8, 100.1) for h in range(1, 40)]
    (tmp_path / I.BARS["SOL"]).write_text(json.dumps(bars))
    st = run(tmp_path, 40)
    assert events(tmp_path) == [("BUY", None)] and st["assets"]["SOL"]["open"]["entry"] == 100


def test_dip_fill_and_stop_loss_then_rebuy(tmp_path):
    bars = [bar(0, 100, 100, 100, 100)]
    setup(tmp_path, bars, [(0, {"kind": "WAIT_DIP", "buy_at": 99.0, "sell_at": 99.64, "invalid": 98.0}),
                           (3, {"kind": "WAIT_DIP", "buy_at": 96.0, "sell_at": 96.62, "invalid": 95.0})])
    run(tmp_path, 1)
    bars += [bar(1, 99.8, 99.9, 98.9, 99.2),           # dip filled at 99.0
             bar(2, 99.2, 99.3, 97.5, 97.8),           # cancel 98.0 broken → STOP at 98.0
             bar(3, 97.8, 97.9, 95.9, 96.5),           # next idea (h3) at 96.0 → re-buy
             bar(4, 96.5, 96.6, 96.3, 96.6)]
    (tmp_path / I.BARS["SOL"]).write_text(json.dumps(bars))
    st = run(tmp_path, 5)
    ev = events(tmp_path)
    assert ev[:4] == [("BUY", None), ("SELL", "STOP"), ("CLOSED", "STOP"), ("BUY", None)]
    assert st["assets"]["SOL"]["open"]["entry"] == 96.0
    assert st["total"]["trades"] == 1 and st["total"]["win_rate"] == 0.0


def test_same_bar_stop_and_target_counts_as_stop(tmp_path):
    bars = [bar(0, 100, 100, 100, 100)]
    setup(tmp_path, bars, [(1, {"kind": "BUY_NOW", "price": 100, "sell_at": 100.65, "invalid": 99.0})])
    run(tmp_path, 1)
    bars += [bar(1, 100, 100.2, 99.9, 100.1), bar(2, 100.1, 101.0, 98.0, 100.0)]
    (tmp_path / I.BARS["SOL"]).write_text(json.dumps(bars))
    run(tmp_path, 3)
    assert ("SELL", "STOP") in events(tmp_path) and ("SELL", "TARGET") not in events(tmp_path)


def test_fees_and_gold_units():
    u = P.buy_units("XAU", 1000.0, 3700.0)
    assert abs(u * (3700.0 + 1.0) - 1000.0) < 1e-9 and P.fee("XAU", 3700.0, u) == u * 1.0
    assert abs(P.fee("SOL", 100.0, 2.0) - 0.15) < 1e-12


def test_history_per_asset_with_exit_prices(tmp_path):
    bars = [bar(0, 100, 100, 100, 100)]
    setup(tmp_path, bars, [(1, {"kind": "BUY_NOW", "price": 100, "sell_at": 100.65, "invalid": 98.0})])
    run(tmp_path, 1)
    bars += [bar(1, 100, 100.2, 99.9, 100.1), bar(2, 100.1, 101.5, 100.0, 101.4)]
    (tmp_path / I.BARS["SOL"]).write_text(json.dumps(bars))
    st = run(tmp_path, 3)
    h = st["assets"]["SOL"]["history"]
    assert len(h) == 1 and h[0]["entry"] == 100 and abs(h[0]["exit"] - 100.65) < 1e-9 and h[0]["why"] == "TARGET"
    assert st["assets"]["SOL"]["since"] == "2026-12-08" and st["assets"]["DOGE"]["history"] == []


def test_old_stats_kept_once(tmp_path):
    bars = [bar(0, 100, 100, 100, 100)]
    setup(tmp_path, bars, [(1, {"kind": "BUY_NOW", "price": 100, "sell_at": 100.65, "invalid": 98.0})])
    (tmp_path / "studies" / "portfolio_stats.json").write_text(json.dumps({"version": "paper-portfolio-0.1", "x": 1}))
    run(tmp_path, 1)
    assert json.loads((tmp_path / P.OLD_STATS).read_text())["x"] == 1
    assert json.loads((tmp_path / "studies" / "portfolio_stats.json").read_text())["version"] == "paper-portfolio-0.2"


def test_asset_added_later_starts_fresh(tmp_path):
    bars = [bar(0, 100, 100, 100, 100)]
    setup(tmp_path, bars, [(0, {"kind": "WAIT_DIP", "buy_at": 50.0, "sell_at": 50.3, "invalid": 49.0})])
    run(tmp_path, 1)
    sp = tmp_path / P.STATE
    s = json.loads(sp.read_text()); s.pop("DOGE"); sp.write_text(json.dumps(s))
    st = run(tmp_path, 2)
    assert st["assets"]["DOGE"]["equity"] == 1000.0 and "DOGE" in json.loads(sp.read_text())


def test_trades_page_is_built_from_the_same_account(tmp_path):
    spec2 = importlib.util.spec_from_file_location("trades02", ROOT / "ledger" / "trades.py")
    T = importlib.util.module_from_spec(spec2); sys.modules["trades02"] = T; spec2.loader.exec_module(T)
    bars = [bar(0, 100, 100, 100, 100)]
    setup(tmp_path, bars, [(1, {"kind": "BUY_NOW", "price": 100, "sell_at": 100.65, "invalid": 98.0})])
    run(tmp_path, 1)
    bars += [bar(1, 100, 100.2, 99.9, 100.1), bar(2, 100.1, 101.5, 100.0, 101.4)]
    (tmp_path / I.BARS["SOL"]).write_text(json.dumps(bars))
    st = run(tmp_path, 3)
    out = T.build(str(tmp_path))
    r = out["trades"][0]
    h = st["assets"]["SOL"]["history"][0]
    assert out["total"]["n"] == 1 and r["entry"] == h["entry"] and r["exit"] == h["exit"] and r["result_pct"] == round(h["pnl_pct"], 4)
    assert r["exit_why"] == "TARGET" and r["minutes"] == 120


def test_curve_does_not_carry_the_old_version(tmp_path):
    bars = [bar(0, 100, 100, 100, 100)]
    setup(tmp_path, bars, [(1, {"kind": "BUY_NOW", "price": 100, "sell_at": 100.65, "invalid": 98.0})])
    (tmp_path / "studies" / "portfolio_stats.json").write_text(json.dumps(
        {"version": "paper-portfolio-0.1", "curve": [{"day": "2026-12-02", "equity": 4000}, {"day": "2026-12-03", "equity": 3900}]}))
    st = run(tmp_path, 1)
    assert len(st["curve"]) == 1 and st["total"]["max_drawdown_pct"] == 0.0


def test_all_opportunities_include_the_missed_ones(tmp_path):
    # two buy ideas one hour apart: the account takes the first, misses the second; both reach the target
    bars = [bar(0, 100, 100, 100, 100)]
    setup(tmp_path, bars, [(1, {"kind": "BUY_NOW", "price": 100, "sell_at": 100.65, "invalid": 98.0}),
                           (2, {"kind": "BUY_NOW", "price": 100, "sell_at": 100.65, "invalid": 98.0})])
    P.OPPS_FROM = ts(0)
    run(tmp_path, 1)
    bars += [bar(1, 100, 100.2, 99.9, 100.1), bar(2, 100.1, 100.3, 100.0, 100.2), bar(3, 100.2, 101.0, 100.1, 100.9)]
    (tmp_path / I.BARS["SOL"]).write_text(json.dumps(bars))
    st = run(tmp_path, 4)
    o = st["assets"]["SOL"]["opps"]
    assert o["n"] == 2 and o["target"] == 2 and o["rate"] == 1.0 and o["open"] == 0
    assert [x["taken"] for x in o["list"]] == [False, True]          # newest first: the second was missed
    assert st["assets"]["SOL"]["trades"] == 1


def test_opportunity_open_and_stop_count(tmp_path):
    bars = [bar(0, 100, 100, 100, 100)]
    setup(tmp_path, bars, [(1, {"kind": "BUY_NOW", "price": 100, "sell_at": 103.0, "invalid": 99.0}),
                           (3, {"kind": "WAIT_DIP", "buy_at": 99.5, "sell_at": 104.0, "invalid": 99.0})])
    P.OPPS_FROM = ts(0)
    run(tmp_path, 1)
    bars += [bar(1, 100, 100.2, 99.9, 100.1), bar(2, 100.1, 100.3, 98.5, 99.0), bar(3, 99.7, 99.8, 99.4, 99.6),
             bar(4, 99.6, 99.9, 99.5, 99.7)]
    (tmp_path / I.BARS["SOL"]).write_text(json.dumps(bars))
    st = run(tmp_path, 5)
    o = st["assets"]["SOL"]["opps"]
    assert (o["n"], o["stop"], o["open"], o["rate"]) == (2, 1, 1, 0.0)


def test_sell_opportunities_for_holders():
    from datetime import timezone as tz
    t0 = ts(0)
    ideas = [{"seq": 9, "at": P._ts(ts(1)), "exp": P._ts(ts(30)), "kind": "SELL_REBUY", "buy_at": 98.0, "sell_at": 100.0,
              "invalid": None, "price": 100.0},
             {"seq": 10, "at": P._ts(ts(1)), "exp": P._ts(ts(30)), "kind": "HOLD_SELL_ABOVE", "buy_at": None, "sell_at": 102.0,
              "invalid": 99.5, "price": 100.0}]
    bars = [bar(1, 100, 100.4, 99.6, 100), bar(2, 100, 100.1, 97.9, 98.2)]
    out = P.sell_opportunities("SOL", ideas, bars, t0)
    got = {o["side"]: o for o in out}
    assert got["SELL_REBUY"]["why"] == "TARGET" and got["SELL_REBUY"]["holder"] is True
    assert got["HOLD_SELL_ABOVE"]["why"] == "STOP"


def test_flip_sells_when_the_holder_plan_says_sell(tmp_path):
    bars = [bar(0, 100, 100, 100, 100)]
    setup(tmp_path, bars, [(1, {"kind": "BUY_NOW", "price": 100, "sell_at": 103.0, "invalid": 99.0})])
    # a holder «بِع ثم اشترِ» recorded at h3, after the entry at h2
    lines = I._load(tmp_path / I.FILE)
    I._append(tmp_path / I.FILE, lines, "IDEA", {"version": I.VERSION, "asset": "SOL", "horizon": "HOURS", "mode": "holder",
              "kind": "SELL_REBUY", "price": 100.4, "buy_at": 99.6, "sell_at": 100.4, "invalid": None,
              "expires": ts(27)}, datetime.fromisoformat(ts(3).replace("Z", "+00:00")))
    run(tmp_path, 1)
    bars += [bar(1, 100, 100.2, 99.9, 100.1), bar(2, 100.1, 100.5, 100.0, 100.4), bar(3, 100.4, 100.6, 100.2, 100.3),
             bar(4, 100.3, 100.4, 100.1, 100.2)]
    (tmp_path / I.BARS["SOL"]).write_text(json.dumps(bars))
    run(tmp_path, 5)
    sells = [e["data"] for e in I._load(tmp_path / P.FILE) if e["kind"] == "SELL"]
    assert sells and sells[0]["why"] == "FLIP" and sells[0]["price"] == 100.4
