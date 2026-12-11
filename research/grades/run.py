#!/usr/bin/env python3
"""grades-0.1 (PREREG.md) — samples as trend-vs-near-0.1, with the grade conditions."""
import importlib.util, json, os, sys
from pathlib import Path
import pandas as pd
ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "backend"))
from goldquant.features import frame_features  # noqa: E402
from goldquant.trend import market_trend  # noqa: E402
from goldquant.outlook import horizon_levels, daily_features, daily_trend_block  # noqa: E402
s = importlib.util.spec_from_file_location("ar", ROOT / "research" / "account_rules" / "run.py")
AR = importlib.util.module_from_spec(s); s.loader.exec_module(AR)
AR.SYM.update({"XRP": "XRPUSDT", "BNB": "BNBUSDT", "DOGE": "DOGEUSDT"})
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
    for a in os.environ.get("ASSETS", "XAU,BTC,ETH,SOL").split(","):
        P = AR.prep(a)
        b = P["bars"]; h1 = b["H1"]; idx = h1.index
        H, L = h1["high"].to_numpy(), h1["low"].to_numpy()
        m30 = b["M15"].resample("30min").agg(AR.AGG).dropna()
        FF = {"M15": frame_features(b["M15"]), "M30": frame_features(m30), "H1": frame_features(h1), "H4": frame_features(b["H4"])}
        TFD = {"M15": "15min", "M30": "30min", "H1": "1h", "H4": "4h"}
        D = h1.resample("1D").agg(AR.AGG).dropna()
        dm = D["close"].rolling(50).mean(); dup = (D["close"] > dm) & (dm > dm.shift(10))
        datr = daily_features(D)["atr20"]
        calm = datr < datr.rolling(120).median()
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
            dS, dR = (price - S["zone_high"]) / atr, (R["zone_low"] - price) / atr
            Z = S if nr == "S" else R
            rows.append({"a": a, "t": t, "hz": "HOURS", "near": nr, "trend": td, "tr": tr,
                         "out": first(H, L, k, k + 48, S["zone_high"], R["zone_low"]),
                         "ratio": (dR / dS if nr == "S" else dS / dR) if min(dS, dR) > 0 else 99.0,
                         "strong": (Z.get("tests") or 0) >= 3 and len(Z.get("timeframes") or []) >= 2,
                         "calm": bool(calm.asof(day)) if day >= calm.index[0] else False})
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
                dS, dR = (px - S["zone_high"]) / a_, (R["zone_low"] - px) / a_
                Z = S if nr == "S" else R
                rows.append({"a": a, "t": t, "hz": hz, "near": nr, "trend": td, "tr": tr,
                             "out": first(H, L, k0, k1, S["zone_high"], R["zone_low"]),
                             "ratio": (dR / dS if nr == "S" else dS / dR) if min(dS, dR) > 0 else 99.0,
                             "strong": (Z.get("tests") or 0) >= 3, "calm": bool(calm.loc[day])})
        print(a, len(rows), flush=True)
    df = pd.DataFrame(rows); df.to_pickle("/tmp/grades.pkl")
    if os.environ.get("CONFIRM"):
        confirm(df); return
    analyse(df)


def confirm(df):
    """CONFIRM.md: CLEAR alone on assets never studied."""
    df = df.dropna(subset=["out"]).copy()
    df["ok"] = df.near == df.out
    rep = {}
    for hz in ("HOURS", "WEEK", "MONTH"):
        g = df[df.hz == hz]; c = g[g.ratio >= 2]
        rep[hz] = {"all": [len(g), round(float(g.ok.mean()) * 100, 1) if len(g) else None],
                   "clear": [len(c), round(float(c.ok.mean()) * 100, 1) if len(c) else None],
                   "by_asset_clear": {a: [len(x), round(float(x.ok.mean()) * 100, 1)] for a, x in c.groupby("a")},
                   "grade_A": bool(len(c) >= 100 and c.ok.mean() >= 0.70)}
        print("CONFIRM", hz, json.dumps(rep[hz]), flush=True)
    (Path(__file__).parent / "confirm.json").write_text(json.dumps(rep, indent=1) + "\n")


def analyse(df):
    import itertools
    btc = {(r.hz, r.t): r.tr for r in df[df.a == "BTC"].itertuples()}
    df = df.dropna(subset=["out"]).copy()
    df["btc"] = [btc.get((h, t)) for h, t in zip(df.hz, df.t)]
    df["ok"] = df.near == df.out
    C = {"CLEAR": df.ratio >= 2, "STRONG": df.strong.astype(bool),
         "AGAINST": ((df.near == "R") & (df.tr == "DOWN")) | ((df.near == "S") & (df.tr == "UP")),
         "BTC": df.a.isin(["ETH", "SOL"]) & (df.btc == df.tr), "CALM": df.calm.astype(bool)}
    singles = {**{k: v for k, v in C.items()}, **{"NOT_" + k: ~v for k, v in C.items()}}
    cands = dict(singles)
    for (k1, v1), (k2, v2) in itertools.combinations(singles.items(), 2):
        if k1.replace("NOT_", "") != k2.replace("NOT_", ""):
            cands[k1 + "&" + k2] = v1 & v2
    dev, hold = df.t < AR.SPLIT, df.t >= AR.SPLIT
    rep = {}
    for hz in ("HOURS", "WEEK", "MONTH"):
        H = df.hz == hz
        base = {"dev": round(float(df.ok[H & dev].mean()) * 100, 1), "hold": round(float(df.ok[H & hold].mean()) * 100, 1)}
        tab = []
        for nm, m in cands.items():
            d, h = df.ok[H & dev & m], df.ok[H & hold & m]
            tab.append((nm, len(d), round(float(d.mean()) * 100, 1) if len(d) else None, len(h), round(float(h.mean()) * 100, 1) if len(h) else None))
        A = [x for x in tab if x[1] >= 150 and x[2] is not None and x[2] >= 70]
        Cc = [x for x in tab if x[1] >= 150 and x[2] is not None and x[2] <= 52]
        a = max(A, key=lambda x: x[2]) if A else None
        c = min(Cc, key=lambda x: x[2]) if Cc else None
        rep[hz] = {"base": base,
                   "A": {"cand": a, "adopted": bool(a and a[3] >= 75 and a[4] is not None and a[4] >= 67)},
                   "C": {"cand": c, "adopted": bool(c and c[3] >= 75 and c[4] is not None and c[4] <= 55)},
                   "singles": [x for x in tab if x[0] in singles]}
        print(hz, json.dumps(rep[hz]), flush=True)
    (Path(__file__).parent / "report.json").write_text(json.dumps(rep, indent=1) + "\n")

if __name__ == "__main__":
    main()
