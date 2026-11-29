#!/usr/bin/env python3
"""reach-0.1 (descriptive, 2026-11-29): P(the H1 low reaches price - k*ATR_H1 within 24 H1 bars), by k.
Every 4 h from 2024-12-01; ATR = goldquant.features.atr(H1, 14) known at the issue hour. Dev < 2026-06-01 <= holdout."""
import json, sys
from pathlib import Path
import numpy as np, pandas as pd
HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import replay as R
from goldquant.features import atr
SPLIT = pd.Timestamp("2026-06-01T00:00:00Z")
KS = [0.25, 0.5, 0.75, 1.0, 1.5, 2.0, 2.5, 3.0, 4.0, 5.0, 6.0]
out = {}
for a in ("XAU", "BTC", "ETH", "SOL"):
    h1 = R.load(a)["H1"]; at = atr(h1).to_numpy(); lo = h1["low"].to_numpy(); cl = h1["close"].to_numpy(); idx = h1.index
    res = {p: {k: [0, 0] for k in KS} for p in ("dev", "holdout")}
    for i in range(50, len(cl) - 24, 4):
        if idx[i] < R.START or not np.isfinite(at[i]) or at[i] <= 0: continue
        if (idx[i + 24] - idx[i]) > pd.Timedelta(hours=30): continue    # skip weekend gaps (XAU)
        per = "dev" if idx[i] < SPLIT else "holdout"
        m = lo[i + 1:i + 25].min()
        for k in KS:
            r = res[per][k]; r[1] += 1; r[0] += int(m <= cl[i] - k * at[i])
    out[a] = {p: {str(k): round(v[0] / v[1], 3) for k, v in d.items()} for p, d in res.items()}
    out[a]["n"] = {p: res[p][KS[0]][1] for p in res}
json.dump(out, open(HERE / "reach_report.json", "w"), indent=1)
for a, v in out.items():
    print(a, v["n"]); print("  dev ", v["dev"]); print("  hold", v["holdout"])
