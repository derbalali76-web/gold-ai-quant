#!/usr/bin/env python3
"""level-strength-0.1 A: resistances (PREREG.md)."""
import importlib.util, json
from pathlib import Path
import numpy as np
import pandas as pd
ROOT = Path(__file__).resolve().parents[2]
s = importlib.util.spec_from_file_location("ar", ROOT / "research" / "account_rules" / "run.py")
AR = importlib.util.module_from_spec(s); s.loader.exec_module(AR)


def strength(z):
    t = int(z.get("tests") or 0); n = len(z.get("timeframes") or z.get("tfs") or [])
    if t >= 3 and n >= 2:
        return "STRONG"
    if (t >= 3 and n == 1) or (t == 2 and n >= 2):
        return "MEDIUM"
    return "WEAK"


def main():
    rows = []
    for a in ["XAU", "BTC", "ETH", "SOL"]:
        P = AR.prep(a)
        h1 = P["bars"]["H1"]; idx = h1.index
        H, L, C = (h1[k].to_numpy() for k in ("high", "low", "close"))
        for t in pd.date_range(AR.START, P["close"]["H1"][-1] - pd.Timedelta("3D"), freq="4h"):
            r = AR.at(P, t)
            if r is None:
                continue
            _, price, lv = r
            atr = lv.get("atr_h1")
            if not atr:
                continue
            gap = 15.0 if a == "XAU" else price * 0.0065
            ss = [z for z in lv["resistances"] if z.get("zone_low") is not None and z["zone_low"] >= price + gap]
            if not ss:
                continue
            S = min(ss, key=lambda z: z["zone_low"])
            k = idx.searchsorted(t)
            if k >= len(idx) - 60:
                continue
            st = S["zone_low"]; T = 15.0 if a == "XAU" else st * 0.0065; tr = 8.0 if a == "XAU" else None
            row = {"a": a, "t": t, "str": strength(S), "reach": False, "bounce": None, "win_h": None, "profit": None,
                   "open_loss": None, "worst": None}
            hit = next((j for j in range(k, min(k + 24, len(L))) if H[j] >= st), None)
            if hit is not None:
                row["reach"] = True
                brk = S["zone_high"] + 0.5 * atr
                for j in range(hit, min(hit + 48, len(L))):
                    if H[j] >= brk:
                        row["bounce"] = False; break
                    if j > hit and L[j] <= st - T:   # the touch bar's high came before its low
                        row["bounce"] = True; break
            rows.append(row)
        print(a, len(rows), flush=True)
    df = pd.DataFrame(rows); df.to_pickle("/tmp/res_strength.pkl")
    rep = {}
    for nm, part in (("dev", df[df.t < AR.SPLIT]), ("hold", df[df.t >= AR.SPLIT]), ("all", df)):
        rep[nm] = {k: {"n": len(g), "reach": round(float(g.reach.mean()) * 100, 1),
                       "bounce": round(float(g[g.reach].bounce.dropna().astype(float).mean()) * 100, 1),
                       "by_asset": {a: round(float(x.bounce.dropna().astype(float).mean()) * 100, 1) for a, x in g[g.reach].groupby("a")}}
                   for k, g in part.groupby("str")}
    (Path(__file__).parent / "report_res.json").write_text(json.dumps(rep, indent=1) + "\n")
    print(json.dumps(rep["all"], indent=1))


if __name__ == "__main__":
    main()
