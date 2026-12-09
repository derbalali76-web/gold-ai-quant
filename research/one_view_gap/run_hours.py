#!/usr/bin/env python3
"""one-view-gap-0.1, HOURS (PREREG.md)."""
import importlib.util, json
from pathlib import Path
import pandas as pd
ROOT = Path(__file__).resolve().parents[2]
s = importlib.util.spec_from_file_location("ar", ROOT / "research" / "account_rules" / "run.py")
AR = importlib.util.module_from_spec(s); s.loader.exec_module(AR)


def strong(z):
    return z.get("zone_low") is not None and z.get("zone_high") is not None and int(z.get("tests") or 0) >= 3 \
        and len(z.get("timeframes") or z.get("tfs") or []) >= 2


def main():
    rows = []
    for a in ["XAU", "BTC", "ETH", "SOL"]:
        P = AR.prep(a)
        h1 = P["bars"]["H1"]; idx = h1.index
        H, L = h1["high"].to_numpy(), h1["low"].to_numpy()
        d = h1["close"].resample("1D").last().dropna(); m = d.rolling(50).mean()
        up = (d > m) & (m > m.shift(10)); up.index = up.index + pd.Timedelta("1D")
        for t in pd.date_range(AR.START, P["close"]["H1"][-1] - pd.Timedelta("3D"), freq="4h"):
            r = AR.at(P, t)
            if r is None:
                continue
            _, price, lv = r
            atr = lv.get("atr_h1")
            if not atr:
                continue
            gap = 15.0 if a == "XAU" else price * 0.0065
            ss = [z for z in lv["supports"] if strong(z) and z["zone_high"] <= price - gap]
            rr = [z for z in lv["resistances"] if strong(z) and z["zone_low"] >= price + gap]
            S = max(ss, key=lambda z: z["zone_high"]) if ss else None
            R = min(rr, key=lambda z: z["zone_low"]) if rr else None
            if not S and not R:
                rows.append({"a": a, "t": t, "fc": "NONE"}); continue
            k = idx.searchsorted(t)
            if k >= len(idx) - 50:
                continue
            v = up.asof(idx[k]); dup = bool(v) if v == v and v is not None else None
            dS = (price - S["zone_high"]) / atr if S else 1e9
            dR = (R["zone_low"] - price) / atr if R else 1e9
            fc = ("DOWN" if dup is False else "UP") if (S and R and abs(dS - dR) < 0.25) else ("DOWN" if dS < dR else "UP")
            lvl = S["zone_high"] if fc == "DOWN" else R["zone_low"]
            oth = (R["zone_low"] if R else None) if fc == "DOWN" else (S["zone_high"] if S else None)
            reach, acc = False, None
            for j in range(k, k + 48):
                got = L[j] <= lvl if fc == "DOWN" else H[j] >= lvl
                bad = oth is not None and (H[j] >= oth if fc == "DOWN" else L[j] <= oth)
                if acc is None and (got or bad):
                    acc = bool(got and not bad)
                if got and j < k + 24:
                    reach = True
            rows.append({"a": a, "t": t, "fc": fc, "reach": reach, "acc": acc, "dist_pct": abs(lvl - price) / price * 100})
        print(a, len(rows), flush=True)
    df = pd.DataFrame(rows); df.to_pickle("/tmp/one_view_gap_hours.pkl")
    rep = {}
    for nm, part in (("dev", df[df.t < AR.SPLIT]), ("hold", df[df.t >= AR.SPLIT])):
        r = {"none_pct": round(float((part.fc == "NONE").mean()) * 100, 1)}
        for fc, g in part[part.fc != "NONE"].groupby("fc"):
            r[fc] = {"n": len(g), "reach": round(float(g.reach.mean()) * 100, 1),
                     "acc": round(float(g.acc.dropna().astype(float).mean()) * 100, 1),
                     "dist_pct_median": round(float(g.dist_pct.median()), 2),
                     "by_asset": {a: [round(float(x.reach.mean()) * 100, 1),
                                      round(float(x.acc.dropna().astype(float).mean()) * 100, 1), len(x)] for a, x in g.groupby("a")}}
        rep[nm] = r
    (Path(__file__).parent / "report_hours.json").write_text(json.dumps(rep, indent=1) + "\n")
    print(json.dumps(rep, indent=1))


if __name__ == "__main__":
    main()
