#!/usr/bin/env python3
"""opps-0.1 per PREREG_OPPS.md."""
import json, math, sys
from pathlib import Path
import numpy as np, pandas as pd
HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
import replay as R
MD = R.ROOT / "market_data" / "crypto"
SPLIT = pd.Timestamp("2025-01-01T00:00:00Z")
TGT = {"XAU": 0.0041, "BTC": 0.0065, "ETH": 0.0065, "SOL": 0.0065, "PAXG": 0.0065}
FEE = {"XAU": 0.00055, "BTC": 0.0015, "ETH": 0.0015, "SOL": 0.0015}
SYM = {"BTC": "BTCUSDT", "ETH": "ETHUSDT", "SOL": "SOLUSDT", "PAXG": "PAXGUSDT"}

def crypto(sym, tf):
    fs = sorted((MD / sym / tf).glob("*.csv.gz"))
    d = pd.concat([pd.read_csv(f) for f in fs])
    d["open_time"] = pd.to_datetime(d["open_time"], utc=True, format="ISO8601")
    return d.drop_duplicates("open_time").set_index("open_time").sort_index()

def h1(a):
    if a == "XAU":
        return R.load("XAU")["H1"]
    return crypto(SYM[a], "1h")

def wilson(k, n, z=1.96):
    if n == 0: return [None, None]
    p = k/n; d = 1+z*z/n; c = p+z*z/(2*n); w = z*math.sqrt(p*(1-p)/n+z*z/(4*n*n)); return [round((c-w)/d,3), round((c+w)/d,3)]

def score(bars, i, a, entry=None):
    """i = index of the entry bar (its open is the entry unless given)."""
    hi, lo, cl, op = bars["high"].values, bars["low"].values, bars["close"].values, bars["open"].values
    e = op[i] if entry is None else entry
    t = e * (1 + TGT[a]); end = min(i + 168, len(cl))
    if end - i < 168: return None
    quick, reached, dd = False, None, 0.0
    for j in range(i, end):
        dd = min(dd, lo[j] / e - 1)
        if hi[j] >= t:
            reached = j; quick = j - i < 24; break
    net = (TGT[a] if reached is not None else cl[end - 1] / e - 1) - FEE[a]
    return {"quick": quick, "stuck": reached is None, "net": net * 100, "dd": dd * 100}

def summ(rs):
    n = len(rs)
    if not n: return {"n": 0}
    k = sum(r["quick"] for r in rs); dd = sorted(r["dd"] for r in rs)
    return {"n": n, "quick": round(k/n, 3), "wilson": wilson(k, n), "stuck": round(sum(r["stuck"] for r in rs)/n, 3),
            "net_mean": round(float(np.mean([r["net"] for r in rs])), 3),
            "dd_median": round(dd[n//2], 2), "dd_p90": round(dd[int(n*0.1)], 2)}

def split(rows):
    return {p: [r for r in rows if (r["t"] < SPLIT) == (p == "dev")] for p in ("dev", "holdout")}

def thin(idx_list, times, gap=pd.Timedelta(hours=24)):
    out, last = [], None
    for i in idx_list:
        if last is None or times[i] - last >= gap: out.append(i); last = times[i]
    return out

def baseline(bars, a):
    rows = []
    for i in range(200, len(bars) - 169, 4):
        s = score(bars, i, a)
        if s: rows.append({**s, "t": bars.index[i]})
    return split(rows)

def verdict(sig, base, nmin=60):
    ok = True
    for p in ("dev", "holdout"):
        s, b = sig[p], base[p]
        if not s.get("n") or s["quick"] < b["quick"] + 0.08 or s["net_mean"] <= b["net_mean"]: ok = False
    if (sig["holdout"].get("n") or 0) < nmin: return "INSUFFICIENT"
    return "USEFUL" if ok else "NOT_USEFUL"

def pool(dct, assets):
    return {p: [r for a in assets for r in dct[a][p]] for p in ("dev", "holdout")}

out = {}
B, BASE = {}, {}
for a in ("XAU", "BTC", "ETH", "SOL"):
    B[a] = h1(a); BASE[a] = baseline(B[a], a)
out["baseline"] = {a: {p: summ(BASE[a][p]) for p in BASE[a]} for a in BASE}
print("baseline", json.dumps(out["baseline"]), flush=True)

def report(name, rows_by_asset, assets, nmin=60):
    res = {a: {p: summ(rows_by_asset[a][p]) for p in ("dev", "holdout")} for a in assets}
    sig = pool(rows_by_asset, assets); base = pool(BASE, assets)
    allr = {p: summ(sig[p]) for p in sig}; allb = {p: summ(base[p]) for p in base}
    out[name] = {"by_asset": res, "pooled": allr, "baseline_pooled": allb, "verdict": verdict(allr, allb, nmin)}
    print(name, out[name]["verdict"], json.dumps(allr), "| base", json.dumps(allb), flush=True)

# S1 flush
S1 = {}
for a in ("BTC", "ETH", "SOL"):
    b = B[a]; r = np.log(b["close"]).diff()
    sd = r.rolling(168).std().shift(1); mv = b["volume"].rolling(168).median().shift(1)
    idx = np.where((r <= -3 * sd) & (b["volume"] >= 3 * mv))[0]
    idx = thin([i for i in idx if i + 1 < len(b)], b.index)
    rows = [dict(score(b, i + 1, a) or {}, t=b.index[i + 1]) for i in idx if score(b, i + 1, a)]
    S1[a] = split(rows)
report("S1_flush", S1, ["BTC", "ETH", "SOL"])

# S2 BTC leads (M15)
m15 = {a: crypto(SYM[a], "15m") for a in ("BTC", "ETH", "SOL")}
S2 = {}
for a in ("ETH", "SOL"):
    bt = m15["BTC"]["close"].pct_change(); al = m15[a]["close"].pct_change().reindex(bt.index)
    sig = bt.index[(bt >= 0.01) & (al <= 0.4 * bt)]
    rows, last = [], None
    hb = B[a]
    for t in sig:
        if last is not None and t - last < pd.Timedelta(hours=24): continue
        mb = m15[a]; k = mb.index.searchsorted(t + pd.Timedelta(minutes=15))
        if k >= len(mb): continue
        e = mb["open"].iloc[k]; et = mb.index[k]
        # path: M15 for 24 h, then H1
        tg = e * (1 + TGT[a]); seg = mb.iloc[k:k + 96]
        hit = np.where(seg["high"].values >= tg)[0]
        j = hb.index.searchsorted(et + pd.Timedelta(hours=24))
        if j + 144 > len(hb): continue
        if len(hit):
            dd = min(0.0, seg["low"].values[:hit[0] + 1].min() / e - 1)
            res = {"quick": True, "stuck": False, "net": (TGT[a] - FEE[a]) * 100, "dd": dd * 100}
        else:
            rest = hb.iloc[j:j + 144]; h2 = np.where(rest["high"].values >= tg)[0]
            dd = min(seg["low"].min(), rest["low"].values[:(h2[0] + 1) if len(h2) else None].min()) / e - 1
            net = TGT[a] if len(h2) else rest["close"].values[-1] / e - 1
            res = {"quick": False, "stuck": not len(h2), "net": (net - FEE[a]) * 100, "dd": dd * 100}
        rows.append({**res, "t": et}); last = t
    S2[a] = split(rows)
report("S2_btc_leads", S2, ["ETH", "SOL"])

# S3 PAXG weekend -> gold Monday
px = crypto("PAXGUSDT", "1h")["close"]; g = B["XAU"]
rows, info = [], []
fri = g.index[(g.index.dayofweek == 4)]
for d in sorted(set(fri.normalize())):
    fl = g.loc[(g.index >= d) & (g.index < d + pd.Timedelta(days=1))]
    if fl.empty: continue
    fclose_t = fl.index[-1]; fclose = fl["close"].iloc[-1]
    mon = g.loc[(g.index > fclose_t) & (g.index < fclose_t + pd.Timedelta(days=4))]
    if mon.empty: continue
    i0 = g.index.get_loc(mon.index[0])
    a0 = px.asof(fclose_t + pd.Timedelta(hours=1)); a1 = px.asof(mon.index[0] - pd.Timedelta(hours=1))
    if pd.isna(a0) or pd.isna(a1): continue
    w = a1 / a0 - 1; gap = mon["open"].iloc[0] / fclose - 1
    day = mon.iloc[:24]; info.append((w, gap, day["close"].iloc[-1] / mon["open"].iloc[0] - 1))
    if w >= 0.005 and gap <= 0.5 * w:
        s = score(g, i0, "XAU")
        if s: rows.append({**s, "t": mon.index[0]})
S3 = {"XAU": split(rows)}
info = np.array(info)
out["S3_info"] = {"weekends": len(info), "corr_w_gap": round(float(np.corrcoef(info[:, 0], info[:, 1])[0, 1]), 3),
                  "corr_w_monday": round(float(np.corrcoef(info[:, 0], info[:, 2])[0, 1]), 3)}
print("S3 info", out["S3_info"])
report("S3_paxg_weekend", S3, ["XAU"], nmin=30)

# S4 crowded shorts
S4 = {}
for a in ("BTC", "ETH", "SOL"):
    fs = sorted((MD / SYM[a] / "funding").glob("*.csv.gz"))
    f = pd.concat([pd.read_csv(x) for x in fs]); f.columns = ["t", "funding"]
    f["t"] = pd.to_datetime(f["t"], utc=True, format="mixed"); f = f.set_index("t").sort_index()["funding"]
    b = B[a]; fr = f.reindex(b.index, method="ffill")
    cond = (fr <= -0.00005) & (b["close"] <= 0.95 * b["close"].shift(72))
    idx = thin([i for i in np.where(cond)[0] if i + 1 < len(b)], b.index)
    rows = [dict(score(b, i + 1, a), t=b.index[i + 1]) for i in idx if score(b, i + 1, a)]
    S4[a] = split(rows)
report("S4_crowded_shorts", S4, ["BTC", "ETH", "SOL"])

# S6 gold hour of day
g = B["XAU"]; hrs = {h: [] for h in range(24)}
for i in range(200, len(g) - 169):
    s = score(g, i, "XAU")
    if s: hrs[g.index[i].hour].append({**s, "t": g.index[i]})
allb = {p: summ([r for h in hrs for r in split(hrs[h])[p]]) for p in ("dev", "holdout")}
out["S6_gold_hours"] = {"all": allb, "hours": {}}
for h in range(24):
    sp = split(hrs[h]); s = {p: summ(sp[p]) for p in sp}
    v = verdict(s, allb, 200) if s["dev"].get("n") else "INSUFFICIENT"
    out["S6_gold_hours"]["hours"][h] = {**s, "verdict": v}
print("S6", {h: (v["holdout"].get("quick"), v["verdict"]) for h, v in out["S6_gold_hours"]["hours"].items()}, "| all", allb)

# S5 ladder vs single
def ladder(bars, i, a):
    hi, lo, cl, op = bars["high"].values, bars["low"].values, bars["close"].values, bars["open"].values
    p = op[i]; end = i + 168
    if end > len(cl): return None
    tot, stuck, filled = 0.0, 0.0, 0
    for k in range(4):
        lvl = p * (1 - 0.01 * k); fi = None
        for j in range(i, end):
            if lo[j] <= lvl or k == 0: fi = j; break
        if fi is None: continue
        filled += 1; tg = lvl * (1 + TGT[a]); hit = False
        for j in range(fi + (0 if k == 0 else 1), end):
            if hi[j] >= tg: hit = True; break
        r = TGT[a] if hit else cl[end - 1] / lvl - 1
        tot += 0.25 * (r - FEE[a]); stuck += 0 if hit else 0.25
    return {"net": tot * 100, "stuck_cap": stuck, "filled": filled}
out["S5_ladder"] = {}
for a in ("XAU", "BTC", "ETH", "SOL"):
    b = B[a]; sg, ld = {"dev": [], "holdout": []}, {"dev": [], "holdout": []}
    for i in range(200, len(b) - 169, 24):
        p = "dev" if b.index[i] < SPLIT else "holdout"
        s = score(b, i, a); l = ladder(b, i, a)
        if s and l: sg[p].append(s); ld[p].append(l)
    out["S5_ladder"][a] = {p: {"n": len(sg[p]),
        "single_net": round(float(np.mean([x["net"] for x in sg[p]])), 3), "single_stuck": round(float(np.mean([x["stuck"] for x in sg[p]])), 3),
        "ladder_net": round(float(np.mean([x["net"] for x in ld[p]])), 3), "ladder_stuck_capital": round(float(np.mean([x["stuck_cap"] for x in ld[p]])), 3),
        "ladder_parts_filled": round(float(np.mean([x["filled"] for x in ld[p]])), 2)} for p in sg}
print("S5", json.dumps(out["S5_ladder"]))
json.dump(out, open(HERE / "opps_report.json", "w"), indent=1, default=str)
