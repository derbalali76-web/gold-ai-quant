#!/usr/bin/env python3
"""orderbook-0.1 per PREREG_ORDERBOOK.md."""
import glob, json, math, sys
from pathlib import Path
import pandas as pd
HERE = Path(__file__).resolve().parent
MD = Path(sys.argv[1]) if len(sys.argv) > 1 else HERE.parents[1] / "market_data"
SYM = {"BTC": "BTCUSDT", "ETH": "ETHUSDT", "SOL": "SOLUSDT"}

def wilson(k, n, z=1.96):
    if n == 0: return [None, None]
    p = k/n; d = 1+z*z/n; c = p+z*z/(2*n); w = z*math.sqrt(p*(1-p)/n+z*z/(4*n*n)); return [round((c-w)/d,3), round((c+w)/d,3)]

rows = []
for a, s in SYM.items():
    bd = pd.concat([pd.read_csv(f) for f in sorted(glob.glob(str(MD / "crypto" / s / "bookdepth" / "*.csv.gz")))])
    bd["hour"] = pd.to_datetime(bd["hour"], utc=True); bd = bd.set_index("hour").sort_index()
    bd["wall"] = bd["bid_1"] / bd["bid_1"].rolling(168, min_periods=48).median().shift(1)
    for r in json.load(open(HERE / f"support_samples_{a}.json")):
        h = pd.Timestamp(r["t"]) - pd.Timedelta(hours=1)
        if h not in bd.index: continue
        x = bd.loc[h]
        rows.append({**r, "imb_1": x["imb_1"], "imb_2": x["imb_2"], "wall": x["wall"]})
print("joined", len(rows), "of", sum(len(json.load(open(HERE / f"support_samples_{a}.json"))) for a in SYM))

def rate(rs):
    n = len(rs); k = sum(r["res"] == "BOUNCE" for r in rs)
    return {"n": n, "bounce": round(k/n, 3) if n else None, "wilson": wilson(k, n),
            "break": round(sum(r["res"] == "BREAK" for r in rs)/n, 3) if n else None}

def split(feat, hi, lo, rs):
    out = {}
    for p in ("dev", "holdout"):
        P = [r for r in rs if r["per"] == p and r[feat] == r[feat]]
        out[p] = {"HIGH": rate([r for r in P if r[feat] >= hi]), "LOW": rate([r for r in P if r[feat] <= lo]),
                  "MID": rate([r for r in P if lo < r[feat] < hi]), "ALL": rate(P)}
        h, l = out[p]["HIGH"]["bounce"], out[p]["LOW"]["bounce"]
        out[p]["diff"] = round(h - l, 3) if h is not None and l is not None else None
    return out

def verdict(o):
    d, hd = o["dev"]["diff"], o["holdout"]["diff"]
    if min(o["holdout"]["HIGH"]["n"], o["holdout"]["LOW"]["n"]) < 60: return "INSUFFICIENT"
    if d is not None and hd is not None and d >= .08 and hd >= .08: return "USEFUL"
    if hd is None or hd < .04: return "NOT_USEFUL"
    return "UNCLEAR"

res = {"primary_imb_1": split("imb_1", .10, -.10, rows), "imb_2": split("imb_2", .10, -.10, rows),
       "wall": split("wall", 1.5, .8, rows),
       "imb_1_strong_only": split("imb_1", .10, -.10, [r for r in rows if r["tests"] >= 3 and r["ntf"] >= 2])}
for k, v in res.items():
    v["verdict"] = verdict(v)
    print(k, v["verdict"], {p: {s: (v[p][s]["n"], v[p][s]["bounce"]) for s in ("HIGH", "MID", "LOW")} for p in ("dev", "holdout")})
res["by_asset_primary"] = {a: split("imb_1", .10, -.10, [r for r in rows if r["asset"] == a]) for a in SYM}
json.dump(res, open(HERE / "orderbook_report.json", "w"), indent=1)
