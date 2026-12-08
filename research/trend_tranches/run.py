#!/usr/bin/env python3
"""trend-tranches-0.1 (PREREG.md, written before this ran)."""
import importlib.util, json, sys
from pathlib import Path
import pandas as pd
ROOT = Path(__file__).resolve().parents[2]
s = importlib.util.spec_from_file_location("ss", ROOT / "research" / "support_scalp" / "run.py")
SS = importlib.util.module_from_spec(s); s.loader.exec_module(SS)
AR, PF = SS.AR, SS.AR.PF
START, SPLIT = AR.START, AR.SPLIT


def market_up(h1):
    d = h1["close"].resample("1D").last().dropna()
    m = d.rolling(50).mean()
    up = (d > m) & (m > m.shift(10))
    up.index = up.index + pd.Timedelta(days=1)
    return up


def sim(a, h1, S, up, N, filt):
    g = a == "XAU"
    cash, units, cost, parts, last_buy = 1000.0, 0.0, 0.0, 0, None
    trades, si, arm = [], 0, None
    peak, mdd, invested_h, pos_start, longest = 1000.0, 0.0, 0, None, 0.0
    start_eq = 1000.0
    rows = list(h1.itertuples())
    for k, r in enumerate(rows):
        ts, o, hi, lo, c = r.Index, float(r.open), float(r.high), float(r.low), float(r.close)
        while si < len(S) and S[si]["t"] <= ts:
            z = S[si]; si += 1
            arm = z if (z["tests"] >= 3 and z["tfs"] >= 2 and z["atr"]) else None
        is_up = bool(up.asof(ts)) if filt else True
        if units > 0:
            avg = cost / units
            px = why = None
            if filt and not is_up:
                px, why = o, "TURN"
            elif hi >= (avg + 15.0 if g else avg * 1.0065):
                px, why = max(o, avg + 15.0 if g else avg * 1.0065), "TARGET"
            if px is not None:
                cash += units * px - PF.fee(a, px, units)
                trades.append({"why": why, "pnl": cash - start_eq, "parts": parts})
                longest = max(longest, (ts - pos_start).total_seconds() / 3600)
                units, cost, parts, last_buy, start_eq, pos_start = 0.0, 0.0, 0, None, cash, None
        if is_up and arm is not None and ts < arm["t"] + pd.Timedelta(hours=4) and o > arm["hi"] and lo <= arm["hi"] and parts < N:
            e = arm["hi"]
            gap_ok = last_buy is None or (e <= last_buy - 25.0 if g else e <= last_buy * 0.985)
            if gap_ok:
                if parts == 0:
                    start_eq, pos_start = cash, ts
                money = cash / (N - parts)
                u = PF.buy_units(a, money, e)
                cash -= u * e + PF.fee(a, e, u)
                units += u; cost += u * e; parts += 1; last_buy = e
                arm = None
        if units > 0:
            invested_h += 1
        eq = cash + units * c
        peak = max(peak, eq); mdd = min(mdd, eq / peak - 1)
    eq = cash + units * float(rows[-1].close)
    if pos_start is not None:
        longest = max(longest, (rows[-1].Index - pos_start).total_seconds() / 3600)
    n = len(trades)
    return {"return_pct": round((eq / 1000 - 1) * 100, 2), "buy_hold_pct": round((float(rows[-1].close) / float(rows[0].open) - 1) * 100, 2),
            "max_dd_pct": round(mdd * 100, 2), "sells": n, "win_pct": round(sum(t["pnl"] > 0 for t in trades) / n * 100, 1) if n else None,
            "turn_exits": sum(t["why"] == "TURN" for t in trades), "invested_pct": round(invested_h / len(rows) * 100, 1),
            "longest_days": round(longest / 24, 1), "open_at_end": units > 0}


def main():
    assets = ["XAU", "BTC", "ETH", "SOL"]
    P, S = SS.samples(assets)
    rep = {}
    for per, (lo, hi) in {"dev": (START, SPLIT), "holdout": (SPLIT, None)}.items():
        rep[per] = {}
        for v, (N, filt) in {"UP-1": (1, True), "UP-2": (2, True), "UP-3": (3, True), "NOFILTER-3": (3, False)}.items():
            rep[per][v] = {}
            for a in assets:
                full = P[a]["bars"]["H1"]
                up = market_up(full)
                h1 = full[(full.index >= lo) & ((full.index < hi) if hi is not None else True)]
                ss = [x for x in S[a] if x["t"] >= lo and (hi is None or x["t"] < hi)]
                rep[per][v][a] = sim(a, h1, ss, up, N, filt)
    (Path(__file__).parent / "report.json").write_text(json.dumps(rep, indent=1) + "\n")
    for per in rep:
        print("==", per)
        for v in rep[per]:
            print(v, " | ".join(f"{a} {x['return_pct']:+.1f}% (hold {x['buy_hold_pct']:+.1f}) dd {x['max_dd_pct']} sells {x['sells']} win {x['win_pct']} turn {x['turn_exits']} inv {x['invested_pct']}% long {x['longest_days']}d"
                               for a, x in rep[per][v].items()))


if __name__ == "__main__":
    main()
