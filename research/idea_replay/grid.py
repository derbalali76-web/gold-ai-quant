#!/usr/bin/env python3
"""grid-0.1 + strength-0.1 per PREREG_GRID.md."""
import json, math, sys
from pathlib import Path
import numpy as np, pandas as pd
HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
from opps import crypto  # noqa: E402  (loader only)
SYM = {"BTC": "BTCUSDT", "ETH": "ETHUSDT", "SOL": "SOLUSDT"}
FEE, TGT, LOTS, CAP = 0.00075, 0.0065, 10, 1000.0
PERIODS = {"dev": ("2021-01-01", "2025-01-01"), "holdout": ("2025-01-01", "2100-01-01")}

def labels(h1):
    d = h1["close"].resample("1D").last().dropna()
    ma = d.rolling(50).mean(); slope = ma - ma.shift(10)
    lr = np.log(d).diff(); sd = lr.rolling(60).std().shift(1)
    z7 = np.log(d / d.shift(7)) / (sd * math.sqrt(7))
    strong = (d < ma) & (slope < 0) & (z7 <= -1)
    medium = ~strong & ((z7 <= -1) | ((d < ma) & (slope < 0)))
    lab = pd.Series(np.where(strong, "STRONG", np.where(medium, "MEDIUM", "MILD")), index=d.index)
    lab[ma.isna() | sd.isna()] = None
    # the label of day D is known at its close → used for every hour of day D+1
    lab.index = lab.index + pd.Timedelta(days=1)
    return lab.reindex(h1.index.floor("1D")).set_axis(h1.index)

def owner_trade(h1, i):
    hi, lo, cl, op = h1["high"].values, h1["low"].values, h1["close"].values, h1["open"].values
    e = op[i]; t = e * (1 + TGT); end = i + 168
    for j in range(i, end):
        if hi[j] >= t: return False, (TGT - 2 * FEE) * 100
    return True, (cl[end - 1] / e - 1 - 2 * FEE) * 100

def grid(h1, lab, variant):
    hi, lo, cl, op = (h1[c].values for c in ("high", "low", "close", "open"))
    pc = np.r_[np.nan, cl[:-1]]
    tr = np.maximum(hi - lo, np.maximum(abs(hi - pc), abs(lo - pc)))
    atr = pd.Series(tr).rolling(14).mean().shift(1).values
    labs = lab.values
    cash, lots, eq, trips, held, ge8 = CAP, [], [], 0, [], 0
    lot_usd = CAP / LOTS
    prev_strong = False
    for k in range(len(cl)):
        strong = labs[k] == "STRONG"
        # sells first (lots bought on earlier bars)
        keep = []
        for (bp, u, bk) in lots:
            if bk < k and hi[k] >= bp * (1 + TGT):
                cash += u * bp * (1 + TGT) * (1 - FEE); trips += 1
            else:
                keep.append((bp, u, bk))
        lots = keep
        if variant == "C" and strong and not prev_strong and lots:
            for (bp, u, bk) in lots: cash += u * op[k] * (1 - FEE)
            lots = []
        prev_strong = strong
        can_buy = not (variant in ("B", "C") and strong) and not np.isnan(atr[k])
        if can_buy and len(lots) < LOTS and cash >= lot_usd * 0.999:
            if not lots:
                p = op[k]
                u = min(lot_usd, cash) / (p * (1 + FEE)); cash -= u * p * (1 + FEE); lots.append((p, u, k))
            else:
                s = max(TGT, atr[k] / cl[k - 1])
                lvl = min(l[0] for l in lots) * (1 - s)
                if lo[k] <= lvl:
                    p = min(op[k], lvl)
                    u = min(lot_usd, cash) / (p * (1 + FEE)); cash -= u * p * (1 + FEE); lots.append((p, u, k))
        eq.append(cash + sum(u * cl[k] for _, u, _ in lots))
        held.append(len(lots)); ge8 += len(lots) >= 8
    eq = np.array(eq); peak = np.maximum.accumulate(eq); mdd = float(((eq / peak) - 1).min())
    return {"ret_pct": round((eq[-1] / CAP - 1) * 100, 2), "max_dd_pct": round(mdd * 100, 2), "round_trips": trips,
            "mean_lots": round(float(np.mean(held)), 2), "share_hours_ge8": round(ge8 / len(cl), 3), "eq": eq}

out = {"strength": {}, "grid": {}}
S = {p: {"MILD": [], "MEDIUM": [], "STRONG": []} for p in PERIODS}
EQ = {p: {v: [] for v in ("A", "B", "C", "HOLD")} for p in PERIODS}
for a, sym in SYM.items():
    h = crypto(sym, "1h")[["open", "high", "low", "close"]].astype(float)
    lab = labels(h)
    for p, (t0, t1) in PERIODS.items():
        hp = h[(h.index >= t0) & (h.index < t1)]; lp = lab[(lab.index >= t0) & (lab.index < t1)]
        for i in range(0, len(hp) - 169, 4):
            L = lp.iloc[i]
            if L is None or (isinstance(L, float) and math.isnan(L)): continue
            S[p][L].append(owner_trade(hp, i))
        res = {}
        for v in ("A", "B", "C"):
            r = grid(hp, lp, v); EQ[p][v].append(r.pop("eq")); res[v] = r
        bh = hp["close"].values / hp["open"].values[0] * CAP * (1 - FEE)
        EQ[p]["HOLD"].append(bh)
        pk = np.maximum.accumulate(bh)
        res["HOLD"] = {"ret_pct": round((bh[-1] / CAP - 1) * 100, 2), "max_dd_pct": round(float((bh / pk - 1).min()) * 100, 2)}
        out["grid"].setdefault(a, {})[p] = res
        print(a, p, json.dumps(res), flush=True)
for p in PERIODS:
    out["strength"][p] = {L: {"n": len(v), "stuck": round(sum(x[0] for x in v) / len(v), 3) if v else None,
                              "net_mean": round(float(np.mean([x[1] for x in v])), 3) if v else None} for L, v in S[p].items()}
    pooled = {}
    for v, lst in EQ[p].items():
        n = min(len(x) for x in lst); e = np.sum([x[:n] for x in lst], axis=0)
        pk = np.maximum.accumulate(e); dd = float((e / pk - 1).min())
        ret = e[-1] / (CAP * len(lst)) - 1
        pooled[v] = {"ret_pct": round(ret * 100, 2), "max_dd_pct": round(dd * 100, 2), "ret_over_dd": round(ret / abs(dd), 3) if dd else None}
    out["grid"].setdefault("pooled", {})[p] = pooled
    print(p, "strength", out["strength"][p]); print(p, "pooled", pooled, flush=True)
st = out["strength"]
out["strength_verdict"] = "USEFUL" if all(st[p]["STRONG"]["stuck"] >= st[p]["MILD"]["stuck"] + 0.05 and st[p]["STRONG"]["net_mean"] < st[p]["MILD"]["net_mean"] for p in PERIODS) else "NOT_USEFUL"
P = out["grid"]["pooled"]
out["grid_verdict"] = {v: ("WORKS" if all(P[p][v]["ret_pct"] > 0 and P[p][v]["ret_over_dd"] >= P[p]["HOLD"]["ret_over_dd"] for p in PERIODS) else "DOES_NOT_WORK") for v in "ABC"}
out["filter_helps"] = {v: all(P[p][v]["max_dd_pct"] > P[p]["A"]["max_dd_pct"] and P[p][v]["ret_over_dd"] > P[p]["A"]["ret_over_dd"] for p in PERIODS) for v in "BC"}
print(out["strength_verdict"], out["grid_verdict"], out["filter_helps"])
json.dump(out, open(HERE / "grid_report.json", "w"), indent=1)
