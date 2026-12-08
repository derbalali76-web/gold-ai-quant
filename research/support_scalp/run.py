#!/usr/bin/env python3
"""support-scalp-0.1 (PREREG.md, written before this ran)."""
import importlib.util, json, sys
from pathlib import Path
import pandas as pd
ROOT = Path(__file__).resolve().parents[2]
s = importlib.util.spec_from_file_location("ar", ROOT / "research" / "account_rules" / "run.py")
AR = importlib.util.module_from_spec(s); s.loader.exec_module(AR)
PF = AR.PF
START, SPLIT = AR.START, AR.SPLIT


def samples(assets):
    P = {a: AR.prep(a) for a in assets}
    out = {a: [] for a in assets}
    for a in assets:
        end = P[a]["close"]["H1"][-1]
        for n, t in enumerate(pd.date_range(START, end, freq="4h")):
            r = AR.at(P[a], t)
            if r is None:
                continue
            tr, price, lv = r
            sup = [z for z in lv["supports"] if z.get("zone_high") is not None and z["zone_high"] < price]
            if not sup:
                continue
            z = max(sup, key=lambda x: x["zone_high"])
            out[a].append({"t": t, "price": price, "atr": lv.get("atr_h1"), "lo": z["zone_low"], "hi": z["zone_high"],
                           "tests": int(z.get("tests") or 0), "tfs": len(z.get("timeframes") or []), "trend": tr})
        print(a, len(out[a]), flush=True)
    return P, out


def sim(a, h1, S, entry="TOUCH", stop="TIGHT", target="OWNER", very=False):
    cash, pos, trades, peak, mdd = 1000.0, None, [], 1000.0, 0.0
    si, arm, touched = 0, None, None
    rows = list(h1.itertuples())
    for k, r in enumerate(rows):
        ts, o, hi, lo, c = r.Index, float(r.open), float(r.high), float(r.low), float(r.close)
        while si < len(S) and S[si]["t"] <= ts:
            z = S[si]; si += 1
            strong = z["tests"] >= (5 if very else 3) and z["tfs"] >= (3 if very else 2)
            arm = z if strong and z["atr"] else None
            touched = None
        if pos is not None:
            px = why = None
            if lo <= pos["stop"]:
                px, why = min(o, pos["stop"]), "STOP"
            elif hi >= pos["target"]:
                px, why = max(o, pos["target"]), "TARGET"
            elif k - pos["k"] >= 12:
                px, why = c, "TIME"
            if px is not None:
                cash += pos["u"] * px - PF.fee(a, px, pos["u"])
                trades.append({"t": pos["t"], "why": why, "pct": (cash - pos["start"]) / pos["start"] * 100})
                pos = None
        elif arm is not None and ts < arm["t"] + pd.Timedelta(hours=4) + pd.Timedelta(hours=3 if entry == "CONFIRM" else 0):
            z = arm
            e = None
            if entry == "TOUCH" and ts < z["t"] + pd.Timedelta(hours=4) and o > z["hi"] and lo <= z["hi"]:
                e = z["hi"]
            elif entry == "CONFIRM":
                if touched is None and ts < z["t"] + pd.Timedelta(hours=4) and o > z["hi"] and lo <= z["hi"]:
                    touched = k
                if touched is not None and k - touched <= 3 and c > z["hi"] and c > o:
                    e = c
            if e is not None:
                atr = z["atr"]
                st = z["lo"] - (0.25 if stop == "TIGHT" else 0.5) * atr
                st = max(st, e - PF.GOLD_MAX_LOSS if a == "XAU" else e * (1 - PF.MAX_LOSS))
                if st < e:
                    risk = e - st
                    tg = (e + 15.0 if a == "XAU" else e * 1.0065) if target == "OWNER" else e + (1.0 if target == "R1" else 1.5) * risk
                    u = PF.buy_units(a, cash, e)
                    start = cash
                    cash -= u * e + PF.fee(a, e, u)
                    pos = {"u": u, "stop": st, "target": tg, "t": ts, "k": k, "start": start}
                    arm = None
                    if entry == "TOUCH" and lo <= st:        # same bar broke through
                        cash += u * st - PF.fee(a, st, u)
                        trades.append({"t": ts, "why": "STOP", "pct": (cash - start) / start * 100}); pos = None
        eq = cash + (pos["u"] * c if pos else 0.0)
        peak = max(peak, eq); mdd = min(mdd, eq / peak - 1)
    eq = cash + (pos["u"] * float(rows[-1].close) if pos else 0.0)
    n = len(trades)
    weeks = max(1.0, (h1.index[-1] - h1.index[0]).days / 7)
    return {"trades": n, "per_week": round(n / weeks, 2), "win_rate": round(sum(t["pct"] > 0 for t in trades) / n * 100, 1) if n else None,
            "mean_pct": round(sum(t["pct"] for t in trades) / n, 3) if n else None, "return_pct": round((eq / 1000 - 1) * 100, 2),
            "max_dd_pct": round(mdd * 100, 2)}


def main():
    assets = ["XAU", "BTC", "ETH", "SOL"]
    P, S = samples(assets)
    rep = {}
    for per, (lo, hi) in {"dev": (START, SPLIT), "holdout": (SPLIT, None)}.items():
        rep[per] = {}
        for entry in ("TOUCH", "CONFIRM"):
            for stop in ("TIGHT", "WIDE"):
                for target in ("OWNER", "R1", "R15"):
                    for very in (False, True):
                        v = f"{entry}/{stop}/{target}/{'VERY' if very else 'STRONG'}"
                        rep[per][v] = {}
                        for a in assets:
                            h1 = P[a]["bars"]["H1"]
                            h1 = h1[(h1.index >= lo) & ((h1.index < hi) if hi is not None else True)]
                            ss = [x for x in S[a] if x["t"] >= lo and (hi is None or x["t"] < hi)]
                            rep[per][v][a] = sim(a, h1, ss, entry, stop, target, very)
    (Path(__file__).parent / "report.json").write_text(json.dumps(rep, indent=1) + "\n")
    for v in rep["dev"]:
        line = f"{v:28s}"
        for a in assets:
            d, h = rep["dev"][v][a], rep["holdout"][v][a]
            line += f" | {a} d{d['mean_pct']}/{d['return_pct']:+.0f}% h{h['mean_pct']}/{h['return_pct']:+.0f}% {h['per_week']}/w {h['win_rate']}%"
        print(line)


if __name__ == "__main__":
    main()
