#!/usr/bin/env python3
"""range-edges-0.1 (PREREG.md, written before this ran)."""
import json, pickle, sys
from pathlib import Path
import numpy as np, pandas as pd
ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "backend"))
from goldquant import price_range as PRG  # noqa: E402
SPLIT = pd.Timestamp("2026-06-01T00:00:00Z"); START = pd.Timestamp("2024-12-01T00:00:00Z")
FEE = {"XAU": None, "BTC": 0.0015, "ETH": 0.0015, "SOL": 0.0015}


def ranges(a, h1):
    pr = json.loads((ROOT / "models" / "range_models.json").read_text())["assets"][a]["4h"]["params"]
    f = PRG.frame(h1.dropna(subset=["close"]), pr["kind"], int(pr["bars"])).set_index("t")
    X = np.column_stack([np.ones(len(f))] + [f[c].to_numpy(dtype=float) for c in pr["cols"]])
    s = np.exp(X @ np.array(pr["beta"]) / 2)
    c = h1["close"].reindex(f.index).to_numpy()
    return pd.DataFrame({"L": c * np.exp(pr["q10"] * s / 100), "H": c * np.exp(pr["q90"] * s / 100)}, index=f.index)


def main():
    P, S = pickle.loads(Path("/tmp/support_samples.pkl").read_bytes())
    rep = {}
    for a in ["XAU", "BTC", "ETH", "SOL"]:
        h1 = P[a]["bars"]["H1"]
        R = ranges(a, h1)
        idx = h1.index; O, Hh, Lw, C = (h1[k].to_numpy() for k in ("open", "high", "low", "close"))
        zs = {z["t"]: z for z in S[a]}
        res = []
        for t in idx[(idx >= START) & (idx.hour % 4 == 0)]:
            last = t - pd.Timedelta(hours=1)
            if last not in R.index or not np.isfinite(R.at[last, "L"]):
                continue
            L, H = float(R.at[last, "L"]), float(R.at[last, "H"])
            w = H - L
            z = zs.get(t)
            atr = z["atr"] if z else None
            sup_ok = bool(z and atr and z["tests"] >= 3 and z["tfs"] >= 2 and abs(z["hi"] - L) <= 0.3 * atr)
            k0 = idx.searchsorted(t)
            for k in range(k0, min(k0 + 4, len(idx))):
                side = "BUY" if (O[k] > L and Lw[k] <= L) else ("SELL" if (O[k] < H and Hh[k] >= H) else None)
                if side is None:
                    continue
                for tgt in ("MID", "OWNER"):
                    e = L if side == "BUY" else H
                    if tgt == "MID":
                        g = (L + H) / 2
                    else:
                        g = (e + 15.0 if side == "BUY" else e - 15.0) if a == "XAU" else (e * 1.0065 if side == "BUY" else e * 0.9935)
                    stop = L - w / 4 if side == "BUY" else H + w / 4
                    out, px = None, None
                    for j in range(k, min(k + 25, len(idx))):
                        if side == "BUY":
                            if Lw[j] <= stop: out, px = "FAIL", stop; break
                            if j > k and Hh[j] >= g: out, px = "WIN", g; break
                        else:
                            if Hh[j] >= stop: out, px = "FAIL", stop; break
                            if j > k and Lw[j] <= g: out, px = "WIN", g; break
                    if out is None:
                        j = min(k + 24, len(idx) - 1); out, px = "TIME", C[j]
                    gross = (px / e - 1) if side == "BUY" else (e / px - 1)
                    fee = (2.0 / e) if a == "XAU" else FEE[a]
                    res.append({"t": t, "side": side, "tgt": tgt, "sup": sup_ok, "out": out, "net": (gross - fee) * 100})
                break
        df = pd.DataFrame(res)
        rep[a] = {}
        for per, part in (("dev", df[df.t < SPLIT]), ("hold", df[df.t >= SPLIT])):
            weeks = max(1, (part.t.max() - part.t.min()).days / 7) if len(part) else 1
            for side in ("BUY", "SELL"):
                for tgt in ("MID", "OWNER"):
                    for filt in (False, True):
                        q = part[(part.side == side) & (part.tgt == tgt) & ((part.sup) if filt else True)]
                        if not len(q):
                            continue
                        rep[a][f"{per}|{side}|{tgt}|{'SUP' if filt else 'ALL'}"] = {
                            "per_week": round(len(q) / weeks, 1), "win_pct": round((q.out == "WIN").mean() * 100, 1),
                            "mean_net_pct": round(q.net.mean(), 3), "n": len(q)}
    (Path(__file__).parent / "report.json").write_text(json.dumps(rep, indent=1) + "\n")
    for a in rep:
        for k, v in rep[a].items():
            print(a, k, v)


if __name__ == "__main__":
    main()
