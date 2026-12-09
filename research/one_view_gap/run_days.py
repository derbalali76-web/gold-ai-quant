#!/usr/bin/env python3
"""one-view-gap-0.1, WEEK / MONTH (PREREG.md)."""
import importlib.util, json, sys
from pathlib import Path
import numpy as np
import pandas as pd
ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "backend"))
from goldquant.outlook import horizon_levels, daily_features  # noqa: E402
s = importlib.util.spec_from_file_location("ar", ROOT / "research" / "account_rules" / "run.py")
AR = importlib.util.module_from_spec(s); s.loader.exec_module(AR)
SPLIT = AR.SPLIT
WIN = {"WEEK": 7, "MONTH": 30}
K = {"WEEK": 1.0, "MONTH": 2.0}


def main():
    rows = []
    for a in ["XAU", "BTC", "ETH", "SOL"]:
        h1 = AR.load(a)["H1"]
        D = h1.resample("1D").agg(AR.AGG).dropna()
        m = D["close"].rolling(50).mean(); up = (D["close"] > m) & (m > m.shift(10))
        atr = daily_features(D)["atr20"]
        H, L, idx = h1["high"].to_numpy(), h1["low"].to_numpy(), h1.index
        for day in D.index[D.index >= AR.START]:
            t = day + pd.Timedelta("1D")              # the daily close
            hist = D[D.index <= day]
            if len(hist) < 300 or t + pd.Timedelta(days=30) > idx[-1]:
                continue
            px, a_ = float(hist["close"].iloc[-1]), float(atr.loc[day])
            if not a_ > 0:
                continue
            for hz in ("WEEK", "MONTH"):
                lv = horizon_levels(hist, px, hz)
                ss = [z for z in lv["supports"] if z["tests"] >= 3 and z["zone_high"] <= px - 0.5 * a_]
                rr = [z for z in lv["resistances"] if z["tests"] >= 3 and z["zone_low"] >= px + 0.5 * a_]
                S = max(ss, key=lambda z: z["zone_high"]) if ss else None
                R = min(rr, key=lambda z: z["zone_low"]) if rr else None
                if not S and not R:
                    continue
                dS = (px - S["zone_high"]) / a_ if S else 1e9
                dR = (R["zone_low"] - px) / a_ if R else 1e9
                if S and R and abs(dS - dR) < 0.25:
                    fc = "UP" if bool(up.loc[day]) else "DOWN"
                else:
                    fc = "DOWN" if dS < dR else "UP"
                k0, k1 = idx.searchsorted(t), idx.searchsorted(t + pd.Timedelta(days=WIN[hz]))
                lvl = S["zone_high"] if fc == "DOWN" else R["zone_low"]
                oth = (R["zone_low"] if R else None) if fc == "DOWN" else (S["zone_high"] if S else None)
                hit, acc, bounce = None, None, None
                for j in range(k0, k1):
                    got = L[j] <= lvl if fc == "DOWN" else H[j] >= lvl
                    bad = oth is not None and (H[j] >= oth if fc == "DOWN" else L[j] <= oth)
                    if acc is None and (got or bad):
                        acc = bool(got and not bad)
                    if got:
                        hit = j; break
                if hit is not None:
                    z = S if fc == "DOWN" else R
                    tg = lvl + K[hz] * a_ if fc == "DOWN" else lvl - K[hz] * a_
                    br = z["zone_low"] - 0.5 * a_ if fc == "DOWN" else z["zone_high"] + 0.5 * a_
                    for j in range(hit, k1):
                        if (L[j] <= br) if fc == "DOWN" else (H[j] >= br):
                            bounce = False; break
                        if j > hit and ((H[j] >= tg) if fc == "DOWN" else (L[j] <= tg)):
                            bounce = True; break
                rows.append({"a": a, "t": t, "hz": hz, "fc": fc, "reach": hit is not None, "acc": acc, "bounce": bounce})
        print(a, len(rows), flush=True)
    df = pd.DataFrame(rows); df.to_pickle("/tmp/one_view_gap_days.pkl")
    rep = {}
    for nm, part in (("dev", df[df.t < SPLIT]), ("hold", df[df.t >= SPLIT])):
        r = {}
        for (hz, fc), g in part.groupby(["hz", "fc"]):
            f = lambda c: round(float(g[c].dropna().astype(float).mean()) * 100, 1)  # noqa: E731
            r[f"{hz}/{fc}"] = {"n": len(g), "reach": f("reach"), "acc": f("acc"), "bounce": f("bounce"),
                               "n_bounce": int(g.bounce.notna().sum()),
                               "by_asset": {a: [round(float(x.reach.mean()) * 100, 1),
                                                round(float(x.acc.dropna().astype(float).mean()) * 100, 1),
                                                round(float(x.bounce.dropna().astype(float).mean()) * 100, 1),
                                                len(x)] for a, x in g.groupby("a")}}
        rep[nm] = r
    (Path(__file__).parent / "report_days.json").write_text(json.dumps(rep, indent=1) + "\n")
    print(json.dumps(rep, indent=1))


if __name__ == "__main__":
    main()
