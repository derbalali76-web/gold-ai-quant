#!/usr/bin/env python3
"""resistance-0.1 (PREREG.md, written before this ran)."""
import importlib.util, json
from pathlib import Path
import pandas as pd
ROOT = Path(__file__).resolve().parents[2]
s = importlib.util.spec_from_file_location("ar", ROOT / "research" / "account_rules" / "run.py")
AR = importlib.util.module_from_spec(s); s.loader.exec_module(AR)
SPLIT = AR.SPLIT


def main():
    rows = []
    for a in ["XAU", "BTC", "ETH", "SOL"]:
        P = AR.prep(a)
        h1 = P["bars"]["H1"]; idx = h1.index
        O, H, L = (h1[k].to_numpy() for k in ("open", "high", "low"))
        d = h1["close"].resample("1D").last().dropna(); m = d.rolling(50).mean()
        up = (d > m) & (m > m.shift(10)); up.index = up.index + pd.Timedelta("1D")
        for t in pd.date_range(AR.START, P["close"]["H1"][-1], freq="4h"):
            r = AR.at(P, t)
            if r is None:
                continue
            tr, price, lv = r
            res = [z for z in lv["resistances"] if z.get("zone_low") is not None and z["zone_low"] > price]
            if not res:
                continue
            z = min(res, key=lambda x: x["zone_low"])
            atr = lv.get("atr_h1")
            if not atr or int(z.get("tests") or 0) < 3 or len(z.get("timeframes") or []) < 2:
                continue
            k0 = idx.searchsorted(t)
            for k in range(k0, min(k0 + 4, len(idx))):
                if O[k] < z["zone_low"] <= H[k]:
                    e = z["zone_low"]
                    g = e - 15.0 if a == "XAU" else e * 0.9935
                    bad = z["zone_high"] + 0.5 * atr
                    out = "FAIL" if H[k] >= bad else None
                    for j in range(k + 1, min(k + 49, len(idx))):
                        if out:
                            break
                        if H[j] >= bad:
                            out = "FAIL"
                        elif L[j] <= g:
                            out = "WIN"
                    v = up.asof(idx[k])
                    rows.append({"a": a, "t": idx[k], "out": out or "NONE", "up": bool(v) if v == v and v is not None else None})
                    break
        print(a, len(rows), flush=True)
    df = pd.DataFrame(rows); df = df[df.out != "NONE"]; df["w"] = (df.out == "WIN").astype(int)
    rep = {}
    for nm, part in (("dev", df[df.t < SPLIT]), ("hold", df[df.t >= SPLIT])):
        weeks = max(1, (part.t.max() - part.t.min()).days / 7)
        rep[nm] = {"n": len(part), "win_pct": round(part.w.mean() * 100, 1),
                   "by_asset": {a: [round(g.w.mean() * 100, 1), round(len(g) / weeks, 1)] for a, g in part.groupby("a")},
                   "by_daily_up": {str(k): [round(g.w.mean() * 100, 1), len(g)] for k, g in part.groupby("up")}}
    (Path(__file__).parent / "report.json").write_text(json.dumps(rep, indent=1) + "\n")
    print(json.dumps(rep, indent=1))


if __name__ == "__main__":
    main()
