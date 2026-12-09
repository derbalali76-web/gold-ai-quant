#!/usr/bin/env python3
"""fast-filter-0.1 (PREREG.md, written before this ran)."""
import importlib.util, json, pickle
from pathlib import Path
import pandas as pd
ROOT = Path(__file__).resolve().parents[2]
s = importlib.util.spec_from_file_location("tt", ROOT / "research" / "trend_trail" / "run.py")
TT = importlib.util.module_from_spec(s); s.loader.exec_module(TT)
PF, START, SPLIT = TT.PF, TT.START, TT.SPLIT


def ups(h1):
    out = {}
    d = h1["close"].resample("1D").last().dropna()
    for name, src, n, back, step in (("D50", d, 50, 10, "1D"), ("D20", d, 20, 5, "1D"),
                                      ("H4-50", h1["close"].resample("4h").last().dropna(), 50, 12, "4h"),
                                      ("H1-100", h1["close"], 100, 24, "1h"), ("H1-50", h1["close"], 50, 12, "1h")):
        m = src.rolling(n).mean()
        u = (src > m) & (m > m.shift(back))
        u.index = u.index + pd.Timedelta(step)
        out[name] = u
    return out


def sim(a, h1, S, up, N=2):
    g = a == "XAU"
    cash, units, cost, parts, last_buy = 1000.0, 0.0, 0.0, 0, None
    trades, si, arm, start_eq, trail = [], 0, None, 1000.0, None
    peak, mdd = 1000.0, 0.0
    rows = list(h1.itertuples())
    for r in rows:
        ts, o, hi, lo, c = r.Index, float(r.open), float(r.high), float(r.low), float(r.close)
        while si < len(S) and S[si]["t"] <= ts:
            z = S[si]; si += 1
            arm = z if (z["tests"] >= 3 and z["tfs"] >= 2 and z["atr"]) else None
        v = up.asof(ts)
        is_up = bool(v) if v == v and v is not None else False
        if units > 0:
            avg = cost / units
            tg = avg + 15.0 if g else avg * 1.0065
            px = why = None
            if not is_up:
                px, why = o, "TURN"
            elif trail is not None:
                trail = max(trail, hi)
                if c <= max(tg, trail - 25.0 if g else trail * 0.985):
                    px, why = c, "TRAIL"
            elif hi >= tg:
                trail = hi
            if px is not None:
                cash += units * px - PF.fee(a, px, units)
                trades.append({"why": why, "pnl": cash - start_eq})
                units, cost, parts, last_buy, start_eq, trail = 0.0, 0.0, 0, None, cash, None
        if is_up and trail is None and arm is not None and ts < arm["t"] + pd.Timedelta(hours=4) and lo <= arm["hi"] < o and parts < N:
            e = arm["hi"]
            if last_buy is None or (e <= last_buy - 25.0 if g else e <= last_buy * 0.985):
                if parts == 0:
                    start_eq = cash
                u = PF.buy_units(a, cash / (N - parts), e)
                cash -= u * e + PF.fee(a, e, u)
                units += u; cost += u * e; parts += 1; last_buy = e
                arm = None
        eq = cash + units * c
        peak = max(peak, eq); mdd = min(mdd, eq / peak - 1)
    eq = cash + units * float(rows[-1].close)
    n = len(trades)
    weeks = max(1.0, (h1.index[-1] - h1.index[0]).days / 7)
    return {"per_week": round(n / weeks, 2), "return_pct": round((eq / 1000 - 1) * 100, 2),
            "buy_hold_pct": round((float(rows[-1].close) / float(rows[0].open) - 1) * 100, 2), "max_dd_pct": round(mdd * 100, 2),
            "win_pct": round(sum(t["pnl"] > 0 for t in trades) / n * 100, 1) if n else None,
            "turns": sum(t["why"] == "TURN" for t in trades), "sells": n}


def main():
    P, S = pickle.loads(Path("/tmp/support_samples.pkl").read_bytes())
    assets = ["XAU", "BTC", "ETH", "SOL"]
    rep = {}
    for per, (lo, hi) in {"dev": (START, SPLIT), "holdout": (SPLIT, None)}.items():
        rep[per] = {}
        for a in assets:
            full = P[a]["bars"]["H1"]
            U = ups(full)
            h1 = full[(full.index >= lo) & ((full.index < hi) if hi is not None else True)]
            ss = [x for x in S[a] if x["t"] >= lo and (hi is None or x["t"] < hi)]
            for name, u in U.items():
                rep[per].setdefault(name, {})[a] = sim(a, h1, ss, u)
    (Path(__file__).parent / "report.json").write_text(json.dumps(rep, indent=1) + "\n")
    for per in rep:
        print("==", per)
        for name in rep[per]:
            print(f"{name:7s}", " | ".join(f"{a} {x['return_pct']:+6.1f}% {x['per_week']}/w win{x['win_pct']} dd{x['max_dd_pct']} t{x['turns']}"
                                       for a, x in rep[per][name].items()))


if __name__ == "__main__":
    main()
