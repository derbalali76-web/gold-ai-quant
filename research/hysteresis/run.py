#!/usr/bin/env python3
"""hysteresis-0.1 (PREREG.md)."""
import importlib.util, json, os, sys
from pathlib import Path
import pandas as pd
ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "backend"))
from goldquant.outlook import horizon_levels, daily_features  # noqa: E402
s = importlib.util.spec_from_file_location("ar", ROOT / "research" / "account_rules" / "run.py")
AR = importlib.util.module_from_spec(s); s.loader.exec_module(AR)
AR.SYM.update({"XRP": "XRPUSDT", "BNB": "BNBUSDT", "DOGE": "DOGEUSDT"})   # owner 2026-12-11: every asset of the app
ASSETS = [a for a in os.environ.get("ASSETS", "XAU,BTC,ETH,SOL,XRP,BNB,DOGE").split(",")]
H_START = pd.Timestamp("2026-01-01T00:00:00Z"); SPLIT = pd.Timestamp("2026-06-01T00:00:00Z")
WIN = {"WEEK": 7, "MONTH": 30}


def first(H, L, k0, k1, s, r):
    for j in range(k0, k1):
        hs, hr = L[j] <= s, H[j] >= r
        if hs or hr:
            return None if (hs and hr) else ("S" if hs else "R")
    return None


def collect():
    rows = []
    for a in ASSETS:
        P = AR.prep(a); b = P["bars"]; h1 = b["H1"]; idx = h1.index
        H, L = h1["high"].to_numpy(), h1["low"].to_numpy()
        D = h1.resample("1D").agg(AR.AGG).dropna()
        dm = D["close"].rolling(50).mean(); dup = (D["close"] > dm) & (dm > dm.shift(10)); datr = daily_features(D)["atr20"]
        for t in pd.date_range(H_START, P["close"]["H1"][-1] - pd.Timedelta("3D"), freq="1h"):
            r = AR.at(P, t)
            if r is None:
                continue
            _, price, lv = r; atr = lv.get("atr_h1")
            if not atr:
                continue
            gap = 15.0 if a == "XAU" else price * 0.0065
            ss = [z for z in lv["supports"] if z.get("zone_high") is not None and z["zone_high"] <= price - gap]
            rr = [z for z in lv["resistances"] if z.get("zone_low") is not None and z["zone_low"] >= price + gap]
            k = idx.searchsorted(t)
            if k >= len(idx) - 50:
                continue
            day = (t - pd.Timedelta("1D")).normalize()
            row = {"a": a, "t": t, "hz": "HOURS", "up": bool(dup.asof(day)), "dS": None, "dR": None, "out": None}
            if ss and rr:
                S = max(z["zone_high"] for z in ss); R = min(z["zone_low"] for z in rr)
                row.update(dS=(price - S) / atr, dR=(R - price) / atr, out=first(H, L, k, k + 48, S, R))
            rows.append(row)
        for day in D.index[D.index >= AR.START]:
            t = day + pd.Timedelta("1D"); hist = D[D.index <= day]
            if len(hist) < 300 or t + pd.Timedelta(days=30) > idx[-1]:
                continue
            px, a_ = float(hist["close"].iloc[-1]), float(datr.loc[day])
            if not a_ > 0:
                continue
            for hz in ("WEEK", "MONTH"):
                lv = horizon_levels(hist, px, hz)
                ss = [z for z in lv["supports"] if z["zone_high"] <= px - 0.5 * a_]
                rr = [z for z in lv["resistances"] if z["zone_low"] >= px + 0.5 * a_]
                row = {"a": a, "t": t, "hz": hz, "up": bool(dup.loc[day]), "dS": None, "dR": None, "out": None}
                if ss and rr:
                    S = max(z["zone_high"] for z in ss); R = min(z["zone_low"] for z in rr)
                    k0, k1 = idx.searchsorted(t), idx.searchsorted(t + pd.Timedelta(days=WIN[hz]))
                    row.update(dS=(px - S) / a_, dR=(R - px) / a_, out=first(H, L, k0, k1, S, R))
                rows.append(row)
        print(a, len(rows), flush=True)
    return pd.DataFrame(rows)


def simulate(g, h):
    prev, shown = None, []
    for r in g.itertuples():
        if r.dS is None or pd.isna(r.dS):
            prev = None; shown.append(None); continue
        near = ("R" if r.up else "S") if abs(r.dS - r.dR) < 0.25 else ("S" if r.dS < r.dR else "R")
        if h is None or prev is None:
            cur = near
        elif prev == "S":
            cur = "R" if r.dR < r.dS - h else "S"
        else:
            cur = "S" if r.dS < r.dR - h else "R"
        prev = cur; shown.append(cur)
    return shown


def main():
    p = Path(os.environ.get("PKL", "/tmp/hysteresis_all.pkl"))
    df = pd.read_pickle(p) if p.exists() else collect()
    df.to_pickle(p)
    rep = {}
    for hz, G in df.groupby("hz"):
        G = G.sort_values(["a", "t"])
        r = {}
        for nm, h in (("NEAR", None), ("HYST0.25", 0.25), ("HYST0.5", 0.5), ("HYST1.0", 1.0)):
            sh = []
            for a, g in G.groupby("a", sort=False):
                sh += simulate(g, h)
            X = G.assign(f=sh)
            parts = {}
            split = SPLIT
            for part, m in (("dev", X.t < split), ("hold", X.t >= split), ("all", X.t == X.t)):
                Y = X[m]
                days = sum((g.t.max() - g.t.min()).total_seconds() / 86400 for _, g in Y.groupby("a")) or 1
                flips = sum(int(((g.f != g.f.shift()) & g.f.notna() & g.f.shift().notna()).sum()) for _, g in Y.groupby("a"))
                acc = Y.dropna(subset=["f", "out"])
                parts[part] = {"n": len(acc), "acc": round(float((acc.f == acc.out).mean()) * 100, 1) if len(acc) else None,
                               "flips_per_asset_day": round(flips / days, 2)}
            r[nm] = parts
        rep[hz] = r
        print(hz, json.dumps(r), flush=True)
    (Path(__file__).parent / "report.json").write_text(json.dumps(rep, indent=1) + "\n")


if __name__ == "__main__":
    main()
