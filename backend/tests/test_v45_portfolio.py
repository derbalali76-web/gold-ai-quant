"""paper-portfolio-0.3: the trend method — daily market filter, two parts, trail after the target, sell on turn."""
import importlib.util
import json
import sys
from datetime import datetime, timedelta, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "ledger"))
spec = importlib.util.spec_from_file_location("portfolio03", ROOT / "ledger" / "portfolio.py")
P = importlib.util.module_from_spec(spec); sys.modules["portfolio03"] = P; spec.loader.exec_module(P)
import ideas as I  # noqa: E402
import market as MK  # noqa: E402

T0 = datetime(2026, 12, 2, 0, tzinfo=timezone.utc)


def ts(h):
    return (T0 + timedelta(hours=h)).strftime("%Y-%m-%dT%H:%M:%SZ")


def daily(up=True, until="2026-12-10"):
    """Closes whose verdict is UP (rising) or DOWN (falling) for every day up to `until`."""
    d0 = datetime(2026, 8, 1)
    out, x = [], 100.0
    while d0.strftime("%Y-%m-%d") <= until:
        x = x * (1.01 if up else 0.99)
        out.append([d0.strftime("%Y-%m-%d"), x]); d0 += timedelta(days=1)
    return out


def setup(tmp, bars, ideas, asset="SOL", up=True, turn_day=None):
    (tmp / "studies").mkdir()
    for a in I.ASSETS:
        (tmp / I.BARS[a]).write_text(json.dumps(bars if a == asset else []))
    dl = daily(True)
    if turn_day:   # a crash on that day: the verdict of that day (applied the next day) becomes DOWN
        dl = [[d, c if d < turn_day else c * 0.5] for d, c in dl]
    if not up:
        dl = daily(False)
    (tmp / MK.DAILY).write_text(json.dumps({asset: dl}))
    (tmp / MK.STATE).write_text(json.dumps({"assets": {asset: MK.state_at(dl)}}))
    lines = []
    for h, d in ideas:
        I._append(tmp / P.IDEAS, lines, "IDEA", {"asset": asset, "horizon": "HOURS", "mode": d.pop("mode", "cash"),
                                                 "version": "beginner-ideas-0.9", "rule": "TREND-0.9",
                                                 "expires": ts(h + 24), **d}, T0 + timedelta(hours=h))


def run(tmp, upto):
    return P.apply(str(tmp), T0 + timedelta(hours=upto))


def bar(h, o, hi, lo, c):
    return [ts(h), o, hi, lo, c]


def events(tmp):
    return [(e["kind"], e["data"].get("why")) for e in I._load(tmp / P.FILE)]


def plan(buy, buy2=None):
    return {"kind": "WAIT_DIP", "price": buy + 1, "buy_at": buy, "buy2_at": buy2 if buy2 is not None else buy * 0.985,
            "sell_at": buy * 1.0065, "invalid": None}


def test_market_state_rule():
    s = MK.state_at(daily(True))
    assert s["up"] is True and s["strong"] is True
    assert MK.state_at(daily(False))["up"] is False
    assert MK.state_at(daily(True)[:30]) is None


def test_buy_half_at_support_then_trail_after_target(tmp_path):
    bars = [bar(0, 101, 101, 101, 101)]
    setup(tmp_path, bars, [(1, plan(100.0))])
    run(tmp_path, 1)
    bars += [bar(1, 101, 101.2, 99.9, 100.5),            # touches 100: part 1 (half the money)
             bar(2, 100.5, 101.0, 100.4, 100.9),         # target 100.65 reached: NOT sold, floor kept
             bar(3, 100.9, 102.5, 100.9, 102.4),         # runs up, peak 102.5
             bar(4, 102.4, 102.4, 100.8, 100.9)]         # close 100.9 <= 102.5 × 0.985 = 100.96: sold (TRAIL)
    (tmp_path / I.BARS["SOL"]).write_text(json.dumps(bars))
    st = run(tmp_path, 5)
    ev = events(tmp_path)
    assert ev == [("BUY", None), ("SELL", "TRAIL"), ("CLOSED", "TRAIL")]
    buy = [e["data"] for e in I._load(tmp_path / P.FILE) if e["kind"] == "BUY"][0]
    assert abs(buy["usd"] - 500.0) < 1e-9 and buy["part"] == 1
    h = st["assets"]["SOL"]["history"][0]
    assert h["why"] == "TRAIL" and h["pnl_usd"] > 0 and len(h["buys"]) == 1


def test_second_part_lower_and_average(tmp_path):
    bars = [bar(0, 101, 101, 101, 101)]
    setup(tmp_path, bars, [(1, plan(100.0, 98.0))])
    run(tmp_path, 1)
    bars += [bar(1, 101, 101, 99.9, 100), bar(2, 100, 100, 97.9, 98.1), bar(3, 98.1, 98.5, 98.0, 98.4)]
    (tmp_path / I.BARS["SOL"]).write_text(json.dumps(bars))
    st = run(tmp_path, 4)
    o = st["assets"]["SOL"]["open"]
    assert len(o["buys"]) == 2 and abs(o["entry"] - 2 / (1 / 100 + 1 / 98)) < 1e-6   # same money twice
    assert o["floor"] is None and o["cancel"] is None


def test_no_buy_while_the_market_is_down(tmp_path):
    bars = [bar(0, 101, 101, 101, 101)]
    setup(tmp_path, bars, [(1, plan(100.0))], up=False)
    run(tmp_path, 1)
    bars += [bar(1, 101, 101, 99.0, 99.5), bar(2, 99.5, 100, 99, 99.8)]
    (tmp_path / I.BARS["SOL"]).write_text(json.dumps(bars))
    run(tmp_path, 3)
    assert events(tmp_path) == []


def test_turn_sells_everything(tmp_path):
    # bars on 2026-12-02; the crash on 2026-12-02 makes the 12-03 verdict DOWN → sold at the first 12-03 bar's open
    bars = [bar(0, 101, 101, 101, 101)]
    setup(tmp_path, bars, [(1, plan(100.0))], turn_day="2026-12-02")
    run(tmp_path, 1)
    bars += [bar(1, 101, 101, 99.9, 100.2), bar(10, 100.2, 100.4, 99.5, 99.6), bar(24, 99.0, 99.2, 98.0, 98.5)]
    (tmp_path / I.BARS["SOL"]).write_text(json.dumps(bars))
    run(tmp_path, 25)
    ev = events(tmp_path)
    assert ("SELL", "TURN") in ev
    sell = [e["data"] for e in I._load(tmp_path / P.FILE) if e["kind"] == "SELL"][0]
    assert sell["price"] == 99.0 and sell["bar"] == ts(24)


def test_no_stop_loss(tmp_path):
    bars = [bar(0, 101, 101, 101, 101)]
    setup(tmp_path, bars, [(1, plan(100.0, 90.0))])
    run(tmp_path, 1)
    bars += [bar(1, 101, 101, 99.9, 100), bar(2, 100, 100, 93, 94), bar(3, 94, 95, 93.5, 94.5)]
    (tmp_path / I.BARS["SOL"]).write_text(json.dumps(bars))
    run(tmp_path, 4)
    assert events(tmp_path) == [("BUY", None)]


def test_fees_and_gold_units():
    u = P.buy_units("XAU", 1000.0, 3700.0)
    assert abs(u * (3700.0 + 1.0) - 1000.0) < 1e-9 and P.fee("XAU", 3700.0, u) == u * 1.0
    assert abs(P.fee("SOL", 100.0, 2.0) - 0.15) < 1e-12
    assert P.target_of("XAU", 3700.0) == 3715.0 and abs(P.trail_of("BTC", 100.0) - 98.5) < 1e-9


def test_old_stats_kept_once(tmp_path):
    bars = [bar(0, 100, 100, 100, 100)]
    setup(tmp_path, bars, [])
    (tmp_path / "studies" / "portfolio_stats.json").write_text(json.dumps({"version": "paper-portfolio-0.2", "x": 1}))
    run(tmp_path, 1)
    assert json.loads((tmp_path / "studies" / "portfolio_02_stats.json").read_text())["x"] == 1
    assert json.loads((tmp_path / "studies" / "portfolio_stats.json").read_text())["version"] == "paper-portfolio-0.3"


def test_trades_page_is_built_from_the_same_account(tmp_path):
    spec2 = importlib.util.spec_from_file_location("trades03", ROOT / "ledger" / "trades.py")
    T = importlib.util.module_from_spec(spec2); sys.modules["trades03"] = T; spec2.loader.exec_module(T)
    bars = [bar(0, 101, 101, 101, 101)]
    setup(tmp_path, bars, [(1, plan(100.0))])
    run(tmp_path, 1)
    bars += [bar(1, 101, 101.2, 99.9, 100.5), bar(2, 100.5, 101.0, 100.4, 100.9), bar(3, 100.9, 102.5, 100.9, 102.4),
             bar(4, 102.4, 102.4, 100.8, 100.9)]
    (tmp_path / I.BARS["SOL"]).write_text(json.dumps(bars))
    st = run(tmp_path, 5)
    out = T.build(str(tmp_path))
    r, h = out["trades"][0], st["assets"]["SOL"]["history"][0]
    assert out["total"]["n"] == 1 and r["exit"] == h["exit"] and r["result_pct"] == round(h["pnl_pct"], 4) and r["exit_why"] == "TRAIL"


def test_trend_opportunity(tmp_path):
    bars = [bar(0, 101, 101, 101, 101)]
    setup(tmp_path, bars, [(1, plan(100.0)), (2, plan(100.2))])
    P.OPPS_FROM = ts(0)
    run(tmp_path, 1)
    bars += [bar(1, 101, 101, 99.9, 100.1), bar(2, 100.1, 100.3, 100.0, 100.2), bar(3, 100.2, 101.2, 100.1, 101.0)]
    (tmp_path / I.BARS["SOL"]).write_text(json.dumps(bars))
    st = run(tmp_path, 4)
    o = st["assets"]["SOL"]["opps"]
    assert o["n"] == 2 and o["target"] == 2 and o["rate"] == 1.0
    assert [x["taken"] for x in o["list"]] == [False, True]


def test_sell_opportunities_for_holders():
    ideas = [{"seq": 9, "at": P._ts(ts(1)), "exp": P._ts(ts(30)), "kind": "SELL_REBUY", "buy_at": 98.0, "sell_at": 100.0,
              "invalid": None, "price": 100.0}]
    out = P.sell_opportunities("SOL", ideas, [bar(1, 100, 100.4, 99.6, 100), bar(2, 100, 100.1, 97.9, 98.2)], ts(0))
    assert out[0]["why"] == "TARGET" and out[0]["holder"] is True


def test_signal_opportunities_buy_and_sell():
    buy = {"seq": 1, "at": P._ts(ts(1)), "exp": P._ts(ts(30)), "kind": "WAIT_DIP", "rule": "SIGNAL-1.0", "buy_at": 100.0,
           "sell_at": 100.65, "invalid": 99.0, "price": 101.0}
    sell = {"seq": 2, "at": P._ts(ts(1)), "exp": P._ts(ts(30)), "kind": "SELL_REBUY", "rule": "SIGNAL-1.0",
            "sell_at": 101.5, "buy_at": 101.5 * 0.9935, "invalid": 102.2, "price": 101.0}
    bars = [bar(1, 101, 101.1, 99.9, 100.2), bar(2, 100.2, 100.8, 100.1, 100.7), bar(3, 100.7, 101.6, 100.6, 101.4),
            bar(4, 101.4, 101.4, 100.7, 100.8)]
    o = P.opportunities("SOL", [buy], bars, ts(0), set(), P.sell_opportunities("SOL", [sell], bars, ts(0)))
    got = {x["side"]: x for x in o["list"]}
    assert got["BUY"]["why"] == "TARGET" and got["SELL_REBUY"]["why"] == "TARGET" and o["rate"] == 1.0
    assert got["SELL_REBUY"]["asset"] == "SOL" and got["BUY"]["asset"] == "SOL"


def test_account_buys_signal_opportunities_with_the_trend_rules(tmp_path):
    bars = [bar(0, 101, 101, 101, 101)]
    setup(tmp_path, bars, [(1, dict(plan(100.0), rule="SIGNAL-1.0", invalid=99.0, buy2_at=None))])
    lines = I._load(tmp_path / P.IDEAS)
    run(tmp_path, 1)
    bars += [bar(1, 101, 101.2, 99.9, 100.5), bar(2, 100.5, 100.6, 98.4, 98.6)]   # part 1 at 100, part 2 at 98.5
    (tmp_path / I.BARS["SOL"]).write_text(json.dumps(bars))
    st = run(tmp_path, 3)
    assert len(st["assets"]["SOL"]["open"]["buys"]) == 2 and len(lines) == 1
