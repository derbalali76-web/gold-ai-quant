#!/usr/bin/env python3
"""gate-0.1 per PREREG_GATE.md (G3 needs levels in the samples and was not run)."""
import gzip, json, sys, math
from pathlib import Path
import pandas as pd
HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import replay as R
SPLIT = pd.Timestamp("2026-06-01T00:00:00Z")
rows = [json.loads(l) for l in gzip.open(HERE / "samples.jsonl.gz", "rt")]
rows = [r for r in rows if r["kind"] == "BUY_NOW"]

def wilson(k, n, z=1.96):
    if n == 0: return (None, None)
    p = k / n; d = 1 + z*z/n; c = p + z*z/(2*n); a = z*math.sqrt(p*(1-p)/n + z*z/(4*n*n))
    return round((c-a)/d, 3), round((c+a)/d, 3)

for a in ("XAU", "BTC", "ETH", "SOL"):
    h1 = R.load(a)["H1"]; hi, lo, idx = h1["high"].to_numpy(), h1["low"].to_numpy(), h1.index
    tb = None
    if a != "XAU":
        raw = R.CS.load_bars(R.ROOT / "market_data", R.SYM[a], "1h")
        tb = (raw["taker_buy_volume"].rolling(4).sum() / raw["volume"].rolling(4).sum())
        tb.index = tb.index + pd.Timedelta(hours=1)
    for r in [x for x in rows if x["asset"] == a]:
        ts = pd.Timestamp(r["t"]); i = int(idx.searchsorted(ts)); p = r["price"]
        tgt, stp = (p + 15, p - 30) if a == "XAU" else (p * 1.0065, p * 0.990)
        win = False
        for j in range(i, min(i + 12, len(hi))):
            up, dn = hi[j] >= tgt, lo[j] <= stp
            if dn: break
            if up: win = True; break
        b = None
        if tb is not None:
            s = tb[:ts]
            b = float(s.iloc[-1]) if len(s) else None
        r["win"], r["tb"], r["per"] = win, b, ("dev" if ts < SPLIT else "holdout")

def stat(rs):
    n = len(rs); k = sum(r["win"] for r in rs)
    return {"n": n, "rate": round(k/n, 3) if n else None, "wilson95": wilson(k, n)}

gates = {
    "G0": lambda r: True,
    "G1": lambda r: r["asset"] != "XAU" and r["tb"] is not None and r["tb"] >= 0.5,
    "G2": lambda r: r["asset"] != "XAU" and r["tb"] is not None and r["tb"] >= 0.55,
}
res = {}
for g, f in gates.items():
    for per in ("dev", "holdout"):
        sel = [r for r in rows if r["per"] == per and f(r)]
        res[f"{g}|{per}"] = stat(sel)
        for a in ("XAU", "BTC", "ETH", "SOL"):
            sa = [r for r in sel if r["asset"] == a]
            if sa: res[f"{g}|{per}|{a}"] = stat(sa)
json.dump(res, open(HERE / "gate_report.json", "w"), indent=1)
for k, v in res.items():
    print(k, v)
