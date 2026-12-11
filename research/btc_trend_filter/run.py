#!/usr/bin/env python3
"""btc-trend-filter-0.1 (PREREG.md)."""
import importlib.util, json, sys
from pathlib import Path
import pandas as pd
ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "backend"))
from goldquant.features import frame_features  # noqa: E402
from goldquant.trend import market_trend  # noqa: E402
from goldquant.outlook import horizon_levels, daily_features, daily_trend_block  # noqa: E402
s = importlib.util.spec_from_file_location("ar", ROOT / "research" / "account_rules" / "run.py")
AR = importlib.util.module_from_spec(s); s.loader.exec_module(AR)
WIN = {"WEEK": 7, "MONTH": 30}


def first(H, L, k0, k1, s, r):
    for j in range(k0, k1):
        hs, hr = L[j] <= s, H[j] >= r
        if hs or hr:
            return None if (hs and hr) else ("S" if hs else "R")
    return None


def near(dS, dR, up):
    if abs(dS - dR) < 0.25:
        return "R" if up else "S"
    return "S" if dS < dR else "R"


def main():
    rows = []
    for a in ["XAU", "BTC", "ETH", "SOL"]:
        P = AR.prep(a)
        b = P["bars"]; h1 = b["H1"]; idx = h1.index
        H, L = h1["high"].to_numpy(), h1["low"].to_numpy()
        m30 = b["M15"].resample("30min").agg(AR.AGG).dropna()
        FF = {"M15": frame_features(b["M15"]), "M30": frame_features(m30), "H1": frame_features(h1), "H4": frame_features(b["H4"])}
        TFD = {"M15": "15min", "M30": "30min", "H1": "1h", "H4": "4h"}
        D = h1.resample("1D").agg(AR.AGG).dropna()
        dm = D["close"].rolling(50).mean(); dup = (D["close"] > dm) & (dm > dm.shift(10))
        datr = daily_features(D)["atr20"]
        # HOURS
        for t in pd.date_range(AR.START, P["close"]["H1"][-1] - pd.Timedelta("3D"), freq="4h"):
            r = AR.at(P, t)
            if r is None:
                continue
            _, price, lv = r
            atr = lv.get("atr_h1")
            if not atr:
                continue
            gap = 15.0 if a == "XAU" else price * 0.0065
            ss = [z for z in lv["supports"] if z.get("zone_high") is not None and z["zone_high"] <= price - gap]
            rr = [z for z in lv["resistances"] if z.get("zone_low") is not None and z["zone_low"] >= price + gap]
            if not ss or not rr:
                continue
            S = max(ss, key=lambda z: z["zone_high"]); R = min(rr, key=lambda z: z["zone_low"])
            k = idx.searchsorted(t)
            if k >= len(idx) - 50:
                continue
            last = {}
            for tf, f in FF.items():
                j = f.index.searchsorted(t - pd.Timedelta(TFD[tf]), side="right") - 1   # last bar closed by t
                if j >= 0:
                    last[tf] = f.iloc[j]
            tr = market_trend(last, "RANGE")["direction"]
            day = (t - pd.Timedelta("1D")).normalize()
            u = bool(dup.asof(day)) if day >= dup.index[0] else False
            nr = near((price - S["zone_high"]) / atr, (R["zone_low"] - price) / atr, u)
            td = "R" if tr == "UP" else ("S" if tr == "DOWN" else nr)
            rows.append({"a": a, "t": t, "hz": "HOURS", "near": nr, "trend": td, "tr": tr,
                         "out": first(H, L, k, k + 48, S["zone_high"], R["zone_low"])})
        # WEEK / MONTH
        for day in D.index[D.index >= AR.START]:
            t = day + pd.Timedelta("1D")
            hist = D[D.index <= day]
            if len(hist) < 300 or t + pd.Timedelta(days=30) > idx[-1]:
                continue
            px, a_ = float(hist["close"].iloc[-1]), float(datr.loc[day])
            if not a_ > 0:
                continue
            for hz in ("WEEK", "MONTH"):
                lv = horizon_levels(hist, px, hz)
                ss = [z for z in lv["supports"] if z["zone_high"] <= px - 0.5 * a_]
                rr = [z for z in lv["resistances"] if z["zone_low"] >= px + 0.5 * a_]
                if not ss or not rr:
                    continue
                S = max(ss, key=lambda z: z["zone_high"]); R = min(rr, key=lambda z: z["zone_low"])
                tr = daily_trend_block(hist, hz)["direction"]
                nr = near((px - S["zone_high"]) / a_, (R["zone_low"] - px) / a_, bool(dup.loc[day]))
                td = "R" if tr == "UP" else ("S" if tr == "DOWN" else nr)
                k0, k1 = idx.searchsorted(t), idx.searchsorted(t + pd.Timedelta(days=WIN[hz]))
                rows.append({"a": a, "t": t, "hz": hz, "near": nr, "trend": td, "tr": tr,
                             "out": first(H, L, k0, k1, S["zone_high"], R["zone_low"])})
        print(a, len(rows), flush=True)
    df = pd.DataFrame(rows); df.to_pickle("/tmp/btc_trend_filter.pkl")
    btc = {(r.hz, r.t): r.tr for r in df[df.a == "BTC"].itertuples()}
    df["btc"] = [btc.get((h, t)) for h, t in zip(df.hz, df.t)]
    df = df.dropna(subset=["out"])
    against = ((df.near == "R") & (df.tr == "DOWN")) | ((df.near == "S") & (df.tr == "UP"))
    crypto2 = df.a.isin(["ETH", "SOL"])
    df["own"] = df.near.where(~against, df.tr.map({"UP": "R", "DOWN": "S"}))
    flt = against & (~crypto2 | (df.btc == df.tr))
    df["filt"] = df.near.where(~flt, df.tr.map({"UP": "R", "DOWN": "S"}))
    f = lambda x, c: round(float((x[c] == x.out).mean()) * 100, 1) if len(x) else None  # noqa: E731
    rep2 = {}
    for nm, part in (("dev", df[df.t < AR.SPLIT]), ("hold", df[df.t >= AR.SPLIT]), ("all", df)):
        r = {}
        for hz, g in part.groupby("hz"):
            ch = g[g.filt != g.near]; co = g[g.own != g.near]
            r[hz] = {"n": len(g), "near": f(g, "near"), "filt": f(g, "filt"), "own_only": f(g, "own"),
                     "n_changed": len(ch), "changed_filt_right": f(ch, "filt"),
                     "n_changed_own": len(co), "changed_own_right": f(co, "own"),
                     "by_asset_changed": {a: [len(x), f(x, "filt")] for a, x in ch.groupby("a")}}
        rep2[nm] = r
    (Path(__file__).parent / "report.json").write_text(json.dumps(rep2, indent=1) + "\n")
    print(json.dumps(rep2, indent=1))
    return
    rep = {}
    for nm, part in (("dev", df[df.t < AR.SPLIT]), ("hold", df[df.t >= AR.SPLIT]), ("all", df)):
        r = {}
        for hz, g in part.groupby("hz"):
            dis = g[g.near != g.trend]
            f = lambda x, c: round(float((x[c] == x.out).mean()) * 100, 1) if len(x) else None  # noqa: E731
            r[hz] = {"n": len(g), "near": f(g, "near"), "trend": f(g, "trend"), "n_disagree": len(dis),
                     "disagree_near": f(dis, "near"), "disagree_trend": f(dis, "trend"),
                     "trend_dirs": g.tr.value_counts().to_dict(),
                     "by_asset": {a: [f(x, "near"), f(x, "trend")] for a, x in g.groupby("a")}}
        rep[nm] = r
    (Path(__file__).parent / "report.json").write_text(json.dumps(rep, indent=1) + "\n")
    print(json.dumps(rep, indent=1))


if __name__ == "__main__":
    main()
