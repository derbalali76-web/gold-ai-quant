#!/usr/bin/env python3
"""account-rules-0.1 (PREREG.md, written before this ran): BASE vs FLIP vs SOFT-p on history."""
from __future__ import annotations

import importlib.util
import json
import sys
from pathlib import Path

import pandas as pd

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "backend"))
from goldquant import crypto_store as CS  # noqa: E402
from goldquant.features import frame_features  # noqa: E402
from goldquant.levels import compute_levels  # noqa: E402
from goldquant.trend import market_trend  # noqa: E402


def _mod(name, path):
    s = importlib.util.spec_from_file_location(name, path)
    m = importlib.util.module_from_spec(s); sys.modules[name] = m; s.loader.exec_module(m)  # noqa: E702
    return m


I = _mod("ideas", ROOT / "ledger" / "ideas.py")
PF = _mod("portfolio", ROOT / "ledger" / "portfolio.py")
CH = _mod("chances", ROOT / "ledger" / "chances.py")
HIST = json.loads((ROOT / "models" / "scenario_history.json").read_text())

START = pd.Timestamp("2024-12-01T00:00:00Z")
SPLIT = pd.Timestamp("2026-06-01T00:00:00Z")
STEP_H = 4
MIN_BARS = {"M15": 600, "M30": 300, "H1": 200, "H4": 100}
MINS = {"M15": 15, "M30": 30, "H1": 60, "H4": 240}
SYM = {"BTC": "BTCUSDT", "ETH": "ETHUSDT", "SOL": "SOLUSDT"}
AGG = {"open": "first", "high": "max", "low": "min", "close": "last"}


def _rs(df, rule):
    return df[["open", "high", "low", "close"]].resample(rule, label="left", closed="left").agg(AGG).dropna()


def load(asset):
    if asset == "XAU":
        base = ROOT / "market_data" / "bars" / "Dukascopy" / "XAUUSD"
        def rd(tf):
            fs = sorted((base / tf).glob("*.csv.gz"))
            df = pd.concat(pd.read_csv(f, index_col=0, parse_dates=True) for f in fs)
            df.index = pd.to_datetime(df.index, utc=True)
            return df[~df.index.duplicated(keep="last")].sort_index()[["open", "high", "low", "close"]]
        m15, h1, h4 = rd("M15"), rd("H1"), rd("H4")
    else:
        m15 = CS.load_bars(ROOT / "market_data", SYM[asset], "15m")[["open", "high", "low", "close"]]
        h1 = CS.load_bars(ROOT / "market_data", SYM[asset], "1h")[["open", "high", "low", "close"]]
        h4 = _rs(h1, "4h")
    return {"M15": m15, "M30": _rs(m15, "30min"), "H1": h1, "H4": h4}


def prep(asset):
    b = load(asset)
    return {"bars": b, "feats": {tf: frame_features(df) for tf, df in b.items()},
            "close": {tf: df.index + pd.Timedelta(minutes=MINS[tf]) for tf, df in b.items()}}


def at(P, t):
    b, F, C = P["bars"], P["feats"], P["close"]
    idx = {tf: int(C[tf].searchsorted(t, side="right")) for tf in b}
    if any(idx[tf] < MIN_BARS[tf] for tf in b) or (t - C["H1"][idx["H1"] - 1]) > pd.Timedelta(hours=2):
        return None
    tr = market_trend({tf: F[tf].iloc[idx[tf] - 1] for tf in b}, "RANGE")["direction"]
    price = float(b["M15"]["close"].iloc[idx["M15"] - 1])
    lv = compute_levels({tf: b[tf].iloc[max(0, idx[tf] - 3000):idx[tf]] for tf in ("M15", "H1", "H4")}, t.to_pydatetime(), price)
    return tr, price, lv


def zones(lv):
    out = []
    for x in lv["supports"][:3]:
        if all(k in x for k in ("zone_low", "zone_high")):
            out.append({"price": x["price"], "zone_low": x["zone_low"], "zone_high": x["zone_high"],
                        "tests": x.get("tests", 0), "timeframes": list(x.get("timeframes") or x.get("tfs") or [])})
    return out or None


def ideas_at(assets):
    P = {a: prep(a) for a in sorted(set(assets) | {"BTC"})}
    end = min(P[a]["close"]["H1"][-1] for a in assets)
    out = {a: [] for a in assets}
    btc = {}
    for n, t in enumerate(pd.date_range(START, end, freq=f"{STEP_H}h")):
        rb = at(P["BTC"], t)
        btc[t] = rb[0] if rb else None
        for a in assets:
            r = rb if a == "BTC" else at(P[a], t)
            if r is None:
                continue
            tr, price, lv = r
            sup = [x["price"] for x in lv["supports"]][:2]
            res = [x["price"] for x in lv["resistances"]][:2]
            atr = lv.get("atr_h1") or None
            row = {"t": t, "price": price, "atr": atr}
            for mode in ("cash", "holder"):
                row[mode] = I.decide(tr, price, sup, res, mode == "holder", a, atr, btc[t] if a in I.FOLLOWS_BTC else None,
                                     None, zones(lv))
            out[a].append(row)
        if n % 500 == 0:
            print(t, n, flush=True)
    return P, out


def p_target(a, entry, stop, target, atr):
    if not atr or not (target > entry > stop):
        return None
    c = CH.outcome_cell((HIST.get("assets") or {}).get(a), (entry - stop) / atr, (target - entry) / atr)
    return None if c is None else c[1]


def simulate(a, h1, rows, flip=False, soft=None):
    cash, pos, trades, curve = 1000.0, None, [], []
    ri, active, used = 0, None, set()
    holder_now = None
    peak, mdd = 1000.0, 0.0
    for ts, r in h1.iterrows():
        o, hi, lo, c = float(r.open), float(r.high), float(r.low), float(r.close)
        flip_now = False
        while ri < len(rows) and rows[ri]["t"] <= ts:
            active = rows[ri]; ri += 1
            holder_now = active["holder"]["kind"]
            if pos is not None and flip and holder_now == "SELL_REBUY":
                flip_now = True
        if pos is not None:
            px, why = None, None
            if flip_now:
                px, why = o, "FLIP"
            elif lo <= pos["stop"]:
                px, why = min(o, pos["stop"]), "STOP"
            elif hi >= pos["target"]:
                px, why = max(o, pos["target"]), "TARGET"
            if px is not None:
                gross = pos["units"] * px
                cash += gross - PF.fee(a, px, pos["units"])
                pnl = cash - pos["start"]
                trades.append({"t": pos["t"], "why": why, "pnl": pnl, "pct": pnl / pos["start"] * 100})
                pos = None
        if pos is None and active is not None and active["t"] + pd.Timedelta(hours=24) > ts and id(active) not in used:
            i = active["cash"]
            entry = None
            if i["kind"] == "BUY_NOW" and active["t"] <= ts:
                entry = o
            elif i["kind"] == "WAIT_DIP" and i.get("buy_at") and lo <= i["buy_at"]:
                entry = min(o, float(i["buy_at"]))
            if entry is not None and i.get("sell_at") and i.get("invalid") is not None and float(i["invalid"]) < entry < float(i["sell_at"]):
                stop = max(float(i["invalid"]), entry - PF.GOLD_MAX_LOSS if a == "XAU" else entry * (1 - PF.MAX_LOSS))
                ok = True
                if soft is not None:
                    pt = p_target(a, entry, stop, float(i["sell_at"]), active["atr"])
                    ok = pt is None or pt >= soft
                if ok:
                    used.add(id(active))
                    u = PF.buy_units(a, cash, entry)
                    start = cash
                    cash -= u * entry + PF.fee(a, entry, u)
                    pos = {"units": u, "stop": stop, "target": float(i["sell_at"]), "t": ts, "start": start}
                    if i["kind"] == "WAIT_DIP" and lo <= stop:
                        cash += u * stop - PF.fee(a, stop, u)
                        trades.append({"t": ts, "why": "STOP", "pnl": cash - start, "pct": (cash - start) / start * 100})
                        pos = None
        eq = cash + (pos["units"] * c if pos else 0.0)
        peak = max(peak, eq); mdd = min(mdd, eq / peak - 1)
    eq = cash + (pos["units"] * float(h1["close"].iloc[-1]) if pos else 0.0)
    return trades, eq, mdd * 100


def summarize(trades, eq, mdd):
    n = len(trades)
    w = sum(1 for t in trades if t["pnl"] > 0)
    return {"trades": n, "win_rate": round(w / n * 100, 1) if n else None, "return_pct": round((eq / 1000 - 1) * 100, 2),
            "max_dd_pct": round(mdd, 2), "exits": {k: sum(1 for t in trades if t["why"] == k) for k in ("TARGET", "STOP", "FLIP")}}


def main():
    assets = ["XAU", "BTC", "ETH", "SOL"]
    P, rows = ideas_at(assets)
    variants = {"BASE": {}, "FLIP": {"flip": True}}
    for p in (0.45, 0.50, 0.55):
        variants[f"SOFT-{p}"] = {"soft": p}
        variants[f"SOFT-{p}+FLIP"] = {"soft": p, "flip": True}
    rep = {}
    for per, (lo, hi) in {"dev": (START, SPLIT), "holdout": (SPLIT, None)}.items():
        rep[per] = {}
        for v, kw in variants.items():
            rep[per][v] = {}
            for a in assets:
                h1 = P[a]["bars"]["H1"]
                h1 = h1[(h1.index >= lo) & ((h1.index < hi) if hi is not None else True)]
                rr = [r for r in rows[a] if r["t"] >= lo and (hi is None or r["t"] < hi)]
                rep[per][v][a] = summarize(*simulate(a, h1, rr, **kw))
            rep[per][v]["ALL_return_pct_avg"] = round(sum(rep[per][v][a]["return_pct"] for a in assets) / len(assets), 2)
    out = Path(__file__).parent / "report.json"
    out.write_text(json.dumps(rep, indent=1) + "\n")
    for per in rep:
        print(per)
        for v in rep[per]:
            print(f"  {v:15s} avg {rep[per][v]['ALL_return_pct_avg']:7.2f}  " + "  ".join(
                f"{a}:{rep[per][v][a]['return_pct']:+.1f}%/{rep[per][v][a]['trades']}t/{rep[per][v][a]['win_rate']}%" for a in assets))


if __name__ == "__main__":
    main()
