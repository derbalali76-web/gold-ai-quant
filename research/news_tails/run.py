#!/usr/bin/env python3
"""news-tails-0.1 (PREREG.md)."""
import importlib.util, json
from pathlib import Path
import numpy as np
import pandas as pd
ROOT = Path(__file__).resolve().parents[2]
s = importlib.util.spec_from_file_location("ar", ROOT / "research" / "account_rules" / "run.py")
AR = importlib.util.module_from_spec(s); s.loader.exec_module(AR)
FEE, GFEE = 0.00075, 1.0


def net(a, buy, sell):
    f = 2 * GFEE if a == "XAU" else FEE * (buy + sell)
    return (sell - buy - f) / buy * 100


def main():
    rows = []
    for a in ["XAU", "BTC", "ETH", "SOL"]:
        h1 = AR.load(a)["H1"]; h1 = h1[h1.index >= AR.START - pd.Timedelta("30D")]
        idx = h1.index; O, H, L, C = (h1[c].to_numpy() for c in ("open", "high", "low", "close"))
        tr = pd.concat([h1.high - h1.low, (h1.high - h1.close.shift()).abs(), (h1.low - h1.close.shift()).abs()], axis=1).max(axis=1)
        atr = tr.ewm(alpha=1 / 14, adjust=False).mean().shift(1).to_numpy()
        ny = idx.tz_convert("America/New_York")
        for i in range(len(idx) - 60):
            if idx[i] < AR.START or ny[i].weekday() >= 5:
                continue
            if ny[i].hour == 8:
                kind = "NEWS"
            elif ny[i].hour == 11:
                kind = "BASE"
            else:
                continue
            p0, A = O[i], atr[i]
            if not A > 0:
                continue
            T = 15.0 if a == "XAU" else None
            for side in ("BUY", "SELL"):
                for k in (1, 2, 3):
                    e = p0 - k * A if side == "BUY" else p0 + k * A
                    f = next((j for j in (i, i + 1) if (L[j] <= e if side == "BUY" else H[j] >= e)), None)
                    for ex in ("T", "P0"):
                        r = {"a": a, "t": idx[i], "kind": kind, "side": side, "k": k, "exit": ex, "fill": f is not None}
                        if f is not None:
                            tg = (e + (T if T else e * 0.0065)) if side == "BUY" else (e - (T if T else e * 0.0065))
                            if ex == "P0":
                                tg = p0
                            out, pnl = "OPEN", None
                            for j in range(f + 1, min(f + 49, len(C))):
                                if (H[j] >= tg) if side == "BUY" else (L[j] <= tg):
                                    out = "WIN"; pnl = net(a, e, tg) if side == "BUY" else net(a, tg, e); break
                            if out == "OPEN":
                                c = C[min(f + 48, len(C) - 1)]
                                pnl = net(a, e, c) if side == "BUY" else net(a, c, e)
                            r.update(out=out, pnl=pnl)
                        rows.append(r)
        print(a, len(rows), flush=True)
    df = pd.DataFrame(rows); df.to_pickle("/tmp/news_tails.pkl")
    rep = {}
    for nm, part in (("dev", df[df.t < AR.SPLIT]), ("hold", df[df.t >= AR.SPLIT]), ("all", df)):
        r = {}
        for key, g in part.groupby(["kind", "side", "k", "exit"]):
            fl = g[g.fill]
            r["/".join(map(str, key))] = {"days": len(g), "fill": round(float(g.fill.mean()) * 100, 1), "n": len(fl),
                                         "win": round(float((fl.out == "WIN").mean()) * 100, 1) if len(fl) else None,
                                         "open": round(float((fl.out == "OPEN").mean()) * 100, 1) if len(fl) else None,
                                         "open_loss": round(float(fl[fl.out == "OPEN"].pnl.mean()), 2) if (fl.out == "OPEN").any() else None,
                                         "mean_net": round(float(fl.pnl.mean()), 3) if len(fl) else None}
        rep[nm] = r
    (Path(__file__).parent / "report.json").write_text(json.dumps(rep, indent=1) + "\n")


if __name__ == "__main__":
    main()
