#!/usr/bin/env python3
"""news-tails-0.2 (PREREG.md)."""
import importlib.util, json
from pathlib import Path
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
            if idx[i] < AR.START or ny[i].weekday() >= 5 or ny[i].hour not in (8, 11):
                continue
            kind = "NEWS" if ny[i].hour == 8 else "BASE"
            p0, A = O[i], atr[i]
            if not A > 0:
                continue
            for side in ("BUY", "SELL"):
                sg = 1 if side == "BUY" else -1
                for k in (2, 3):
                    e = p0 - sg * k * A
                    f = next((j for j in (i, i + 1) if (L[j] <= e if side == "BUY" else H[j] >= e)), None)
                    if f is None:
                        continue
                    for m in (1, 2, 3):
                        for st in (None, 1, 2):
                            tg = e + sg * m * A; sp = None if st is None else e - sg * st * A
                            out, px = "OPEN", None
                            for j in range(f, min(f + 49, len(C))):
                                if sp is not None and ((L[j] <= sp) if side == "BUY" else (H[j] >= sp)):
                                    out, px = "STOP", sp; break
                                if j > f and ((H[j] >= tg) if side == "BUY" else (L[j] <= tg)):
                                    out, px = "WIN", tg; break
                            if px is None:
                                px = C[min(f + 48, len(C) - 1)]
                            rows.append({"a": a, "t": idx[i], "kind": kind, "side": side, "k": k, "m": m,
                                         "st": "none" if st is None else st, "out": out,
                                         "pnl": net(a, e, px) if side == "BUY" else net(a, px, e)})
        print(a, len(rows), flush=True)
    df = pd.DataFrame(rows)
    rep = {}
    for nm, part in (("dev", df[df.t < AR.SPLIT]), ("hold", df[df.t >= AR.SPLIT]), ("all", df)):
        rep[nm] = {"/".join(map(str, key)): {"n": len(g), "win": round(float((g.out == "WIN").mean()) * 100, 1),
                                             "stop": round(float((g.out == "STOP").mean()) * 100, 1),
                                             "open": round(float((g.out == "OPEN").mean()) * 100, 1),
                                             "net": round(float(g.pnl.mean()), 3)}
                   for key, g in part.groupby(["kind", "side", "k", "m", "st"])}
    (Path(__file__).parent / "report.json").write_text(json.dumps(rep, indent=1) + "\n")


if __name__ == "__main__":
    main()
