#!/usr/bin/env python3
"""support-strength-0.1 (PREREG.md)."""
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
            ss = [z for z in lv["supports"] if z.get("zone_high") is not None and z["zone_high"] <= price - gap]
            if not ss:
                continue
            S = max(ss, key=lambda z: z["zone_high"])
            k = idx.searchsorted(t)
            if k >= len(idx) - 60:
                continue
            st = S["zone_high"]; T = 15.0 if a == "XAU" else st * 0.0065; tr = 8.0 if a == "XAU" else None
            row = {"a": a, "t": t, "str": strength(S), "reach": False, "bounce": None, "win_h": None, "profit": None,
                   "open_loss": None, "worst": None}
            hit = next((j for j in range(k, min(k + 24, len(L))) if L[j] <= st), None)
            if hit is not None:
                row["reach"] = True
                brk = S["zone_low"] - 0.5 * atr
                for j in range(hit, min(hit + 48, len(L))):
                    if L[j] <= brk:
                        row["bounce"] = False; break
                    if j > hit and H[j] >= st + T:   # the touch bar's high came before its low
                        row["bounce"] = True; break
                end = min(hit + 30 * 24, len(L) - 1); peak = None; worst = 0.0
                for j in range(hit, end + 1):
                    worst = min(worst, (L[j] - st) / st * 100)
                    if j == hit:
                        continue
                    if peak is None and H[j] >= st + T:
                        peak = H[j]
                    elif peak is not None:
                        peak = max(peak, H[j])
                        stop = peak - tr if tr else peak * (1 - 0.004)
                        if L[j] <= stop:
                            row["win_h"] = j - hit; row["profit"] = (stop - st) / st * 100; break
                if row["win_h"] is None and peak is None:
                    row["open_loss"] = (C[end] - st) / st * 100
                row["worst"] = worst
            rows.append(row)
        print(a, len(rows), flush=True)
    df = pd.DataFrame(rows); df.to_pickle("/tmp/support_strength.pkl")
    rep = {}
    for nm, part in (("dev", df[df.t < AR.SPLIT]), ("hold", df[df.t >= AR.SPLIT]), ("all", df)):
        r = {}
        for sname, g in part.groupby("str"):
            h = g[g.reach]
            w = h.win_h.dropna()
            r[sname] = {"n": len(g), "reach": round(float(g.reach.mean()) * 100, 1),
                        "bounce": round(float(h.bounce.dropna().astype(float).mean()) * 100, 1),
                        "win_1d": round(float((h.win_h <= 24).mean()) * 100, 1),
                        "win_7d": round(float((h.win_h <= 168).mean()) * 100, 1),
                        "win_30d": round(float(h.win_h.notna().mean()) * 100, 1),
                        "profit_med": round(float(h.profit.median()), 2), "days_to_win_med": round(float(w.median()) / 24, 1),
                        "open_30d": round(float(h.open_loss.notna().mean()) * 100, 1),
                        "open_loss_med": round(float(h.open_loss.median()), 2), "worst_med": round(float(h.worst.median()), 2),
                        "by_asset": {a: [round(float(x.bounce.dropna().astype(float).mean()) * 100, 1), int(x.reach.sum())]
                                     for a, x in h.groupby("a")}}
        rep[nm] = r
    (Path(__file__).parent / "report.json").write_text(json.dumps(rep, indent=1) + "\n")
    print(json.dumps(rep["hold"], indent=1))


if __name__ == "__main__":
    main()
