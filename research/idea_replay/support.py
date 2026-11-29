#!/usr/bin/env python3
"""support-0.1 per PREREG_SUPPORT.md."""
import json, math, sys
from pathlib import Path
import numpy as np, pandas as pd
HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import replay as R
SPLIT = pd.Timestamp("2026-06-01T00:00:00Z")
END = pd.Timestamp("2026-11-20T00:00:00Z")

def wilson(k, n, z=1.96):
    if n == 0: return [None, None]
    p = k / n; d = 1 + z*z/n; c = p + z*z/(2*n); a = z*math.sqrt(p*(1-p)/n + z*z/(4*n*n))
    return [round((c-a)/d, 3), round((c+a)/d, 3)]

rows = []
assets = sys.argv[1].split(",") if len(sys.argv) > 1 else ["XAU", "BTC", "ETH", "SOL"]
for a in assets:
    P = R.prep(a)
    h1 = P["bars"]["H1"]; hi, lo, idx = h1["high"].to_numpy(), h1["low"].to_numpy(), h1.index
    used = set()
    for n, t in enumerate(pd.date_range(R.START, END, freq="4h", tz="UTC")):
        r = R.at(P, t)
        if r is None: continue
        _, price, lv = r
        sup = [s for s in lv["supports"] if s["zone_high"] < price]
        if not sup: continue
        s1 = sup[0]; atr = lv.get("atr_h1") or 0.0
        i = int(idx.searchsorted(t))
        j = None
        for k in range(i, min(i + 24, len(lo))):
            if lo[k] <= s1["zone_high"]: j = k; break
        if j is None or (a, j) in used: continue
        used.add((a, j))
        entry = s1["zone_high"]; tgt = entry + 15 if a == "XAU" else entry * 1.0065
        brk = s1["zone_low"] - 0.5 * atr
        res = "NEITHER"
        if lo[j] <= brk: res = "BREAK"
        else:
            for k in range(j + 1, min(j + 13, len(hi))):
                if lo[k] <= brk: res = "BREAK"; break
                if hi[k] >= tgt: res = "BOUNCE"; break
        tf = s1.get("timeframes") or []
        rows.append({"asset": a, "t": idx[j].strftime("%Y-%m-%dT%H:%M:%SZ"), "res": res, "tests": s1["tests"], "ntf": len(tf),
                     "flip": bool(s1.get("role_flip")), "per": "dev" if idx[j] < SPLIT else "holdout"})
        if n % 300 == 0: print(a, t, len(rows), flush=True)
json.dump(rows, open(HERE / f"support_samples_{'_'.join(assets)}.json", "w"))
print("done", len(rows))
