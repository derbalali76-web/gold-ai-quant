#!/usr/bin/env python3
"""trend-trail-0.1 (PREREG.md, written before this ran)."""
import importlib.util, json, pickle, sys
from pathlib import Path
import pandas as pd
ROOT = Path(__file__).resolve().parents[2]
s = importlib.util.spec_from_file_location("ss", ROOT / "research" / "support_scalp" / "run.py")
SS = importlib.util.module_from_spec(s); s.loader.exec_module(SS)
AR, PF = SS.AR, SS.AR.PF
START, SPLIT = AR.START, AR.SPLIT
CACHE = Path("/tmp/support_samples.pkl")


def daily(h1):
    d = h1["close"].resample("1D").last().dropna()
    m20, m50 = d.rolling(20).mean(), d.rolling(50).mean()
    up = (d > m50) & (m50 > m50.shift(10))
    strong = up & (d > m20) & (m20 > m50)
    for x in (up, strong):
        x.index = x.index + pd.Timedelta(days=1)
    return up, strong


def sim(a, h1, S, up, strong, mode, N=2):
    g = a == "XAU"
    cash, units, cost, parts, last_buy = 1000.0, 0.0, 0.0, 0, None
    trades, si, arm, start_eq = [], 0, None, 1000.0
    peak, mdd, trail = 1000.0, 0.0, None
    rows = list(h1.itertuples())
    for r in rows:
        ts, o, hi, lo, c = r.Index, float(r.open), float(r.high), float(r.low), float(r.close)
        while si < len(S) and S[si]["t"] <= ts:
            z = S[si]; si += 1
            arm = z if (z["tests"] >= 3 and z["tfs"] >= 2 and z["atr"]) else None
        is_up, is_strong = bool(up.asof(ts)), bool(strong.asof(ts))
        if units > 0:
            avg = cost / units
            tg = avg + 15.0 if g else avg * 1.0065
            px = why = None
            if not is_up:
                px, why = (max(o, trail["floor"]) if trail else o), "TURN"
            elif trail is not None:
                trail["hi"] = max(trail["hi"], hi)
                if mode == "TRAIL-STRONG" and not is_strong:
                    px, why = max(o, trail["floor"]), "CALM"
                elif c <= max(trail["floor"], trail["hi"] - 25.0 if g else trail["hi"] * 0.985):
                    px, why = max(c, trail["floor"]), "TRAIL"
            elif hi >= tg:
                if mode == "TRAIL-ALL" or (mode == "TRAIL-STRONG" and is_strong):
                    trail = {"floor": tg, "hi": hi}
                else:
                    px, why = max(o, tg), "TARGET"
            if px is not None:
                cash += units * px - PF.fee(a, px, units)
                trades.append({"why": why, "pnl": cash - start_eq, "pct": (cash - start_eq) / start_eq * 100})
                units, cost, parts, last_buy, start_eq, trail = 0.0, 0.0, 0, None, cash, None
        if is_up and trail is None and arm is not None and ts < arm["t"] + pd.Timedelta(hours=4) and o > arm["hi"] and lo <= arm["hi"] and parts < N:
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
    wins = [t["pct"] for t in trades if t["pnl"] > 0]
    return {"return_pct": round((eq / 1000 - 1) * 100, 2), "buy_hold_pct": round((float(rows[-1].close) / float(rows[0].open) - 1) * 100, 2),
            "max_dd_pct": round(mdd * 100, 2), "sells": n, "win_pct": round(len(wins) / n * 100, 1) if n else None,
            "mean_win_pct": round(sum(wins) / len(wins), 2) if wins else None,
            "exits": {w: sum(t["why"] == w for t in trades) for w in ("TARGET", "TRAIL", "CALM", "TURN")}}


def main():
    assets = ["XAU", "BTC", "ETH", "SOL"]
    if CACHE.exists():
        P, S = pickle.loads(CACHE.read_bytes())
    else:
        P, S = SS.samples(assets)
        CACHE.write_bytes(pickle.dumps((P, S)))
    rep = {}
    for per, (lo, hi) in {"dev": (START, SPLIT), "holdout": (SPLIT, None)}.items():
        rep[per] = {}
        for mode in ("FIXED", "TRAIL-STRONG", "TRAIL-ALL"):
            rep[per][mode] = {}
            for a in assets:
                full = P[a]["bars"]["H1"]
                up, strong = daily(full)
                h1 = full[(full.index >= lo) & ((full.index < hi) if hi is not None else True)]
                ss = [x for x in S[a] if x["t"] >= lo and (hi is None or x["t"] < hi)]
                rep[per][mode][a] = sim(a, h1, ss, up, strong, mode)
    (Path(__file__).parent / "report.json").write_text(json.dumps(rep, indent=1) + "\n")
    for per in rep:
        print("==", per)
        for m in rep[per]:
            print(m, " | ".join(f"{a} {x['return_pct']:+.1f}% (hold {x['buy_hold_pct']:+.1f}) dd {x['max_dd_pct']} n {x['sells']} win {x['win_pct']} avgwin {x['mean_win_pct']} {x['exits']}"
                               for a, x in rep[per][m].items()))


if __name__ == "__main__":
    main()
