#!/usr/bin/env python3
"""month-gap-0.1 (PREREG.md)."""
import importlib.util, json, sys
from pathlib import Path
import pandas as pd
ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "backend"))
from goldquant.outlook import horizon_levels, daily_features  # noqa: E402
s = importlib.util.spec_from_file_location("ar", ROOT / "research" / "account_rules" / "run.py")
AR = importlib.util.module_from_spec(s); s.loader.exec_module(AR)


def pick(lv, px, a_, k, up):
    ss = [z for z in lv["supports"] if z["zone_high"] <= px - k * a_]
    rr = [z for z in lv["resistances"] if z["zone_low"] >= px + k * a_]
    S = max(ss, key=lambda z: z["zone_high"]) if ss else None
    R = min(rr, key=lambda z: z["zone_low"]) if rr else None
    if not S and not R:
        return None
    dS = (px - S["zone_high"]) / a_ if S else 1e9
    dR = (R["zone_low"] - px) / a_ if R else 1e9
    fc = ("UP" if up else "DOWN") if (S and R and abs(dS - dR) < 0.25) else ("DOWN" if dS < dR else "UP")
    lvl = S["zone_high"] if fc == "DOWN" else R["zone_low"]
    oth = (R["zone_low"] if R else None) if fc == "DOWN" else (S["zone_high"] if S else None)
    return fc, lvl, oth


def main():
    rows = []
    for a in ["XAU", "BTC", "ETH", "SOL"]:
        h1 = AR.load(a)["H1"]; idx = h1.index
        H, L = h1["high"].to_numpy(), h1["low"].to_numpy()
        D = h1.resample("1D").agg(AR.AGG).dropna()
        m = D["close"].rolling(50).mean(); up = (D["close"] > m) & (m > m.shift(10))
        atr = daily_features(D)["atr20"]
        for day in D.index[D.index >= AR.START]:
            t = day + pd.Timedelta("1D"); hist = D[D.index <= day]
            if len(hist) < 300 or t + pd.Timedelta(days=30) > idx[-1]:
                continue
            px, a_ = float(hist["close"].iloc[-1]), float(atr.loc[day])
            if not a_ > 0:
                continue
            wk = pick(horizon_levels(hist, px, "WEEK"), px, a_, 0.5, bool(up.loc[day]))
            lvm = horizon_levels(hist, px, "MONTH")
            k0, k1 = idx.searchsorted(t), idx.searchsorted(t + pd.Timedelta(days=30))
            for k in (0.5, 1.0, 2.0):
                p = pick(lvm, px, a_, k, bool(up.loc[day]))
                if p is None:
                    rows.append({"a": a, "t": t, "k": k, "has": False}); continue
                fc, lvl, oth = p
                acc, reach = None, False
                for j in range(k0, k1):
                    got = L[j] <= lvl if fc == "DOWN" else H[j] >= lvl
                    bad = oth is not None and (H[j] >= oth if fc == "DOWN" else L[j] <= oth)
                    if acc is None and (got or bad) and oth is not None:
                        acc = bool(got and not bad)
                    if got:
                        reach = True; break
                same = wk is not None and wk[0] == fc and abs(wk[1] - lvl) < 1e-9
                rows.append({"a": a, "t": t, "k": k, "has": True, "acc": acc, "reach": reach, "same": same,
                             "dist_atr": abs(lvl - px) / a_})
        print(a, len(rows), flush=True)
    df = pd.DataFrame(rows); df.to_pickle("/tmp/month_gap.pkl")
    rep = {}
    for nm, part in (("dev", df[df.t < AR.SPLIT]), ("hold", df[df.t >= AR.SPLIT]), ("all", df)):
        r = {}
        for k, g in part.groupby("k"):
            h = g[g.has]
            r[str(k)] = {"days": len(g), "with_forecast": round(float(g.has.mean()) * 100, 1),
                         "acc": round(float(h.acc.dropna().astype(float).mean()) * 100, 1), "n_acc": int(h.acc.notna().sum()),
                         "reach": round(float(h.reach.mean()) * 100, 1), "same_as_week": round(float(h.same.mean()) * 100, 1),
                         "dist_atr_median": round(float(h.dist_atr.median()), 2)}
        rep[nm] = r
    (Path(__file__).parent / "report.json").write_text(json.dumps(rep, indent=1) + "\n")
    print(json.dumps(rep, indent=1))


if __name__ == "__main__":
    main()
