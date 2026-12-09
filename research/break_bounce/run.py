#!/usr/bin/env python3
"""break-bounce-0.1 (PREREG.md, written before this ran)."""
import json, pickle
from pathlib import Path
import pandas as pd
SPLIT = pd.Timestamp("2026-06-01T00:00:00Z")


def main():
    P, S = pickle.loads(Path("/tmp/support_samples.pkl").read_bytes())
    rows = []
    for a in ["XAU", "BTC", "ETH", "SOL"]:
        h1 = P[a]["bars"]["H1"]
        d = h1["close"].resample("1D").last().dropna(); m = d.rolling(50).mean()
        dup = (d > m) & (m > m.shift(10)); dup.index = dup.index + pd.Timedelta("1D")
        idx = h1.index
        O, H, L, C = (h1[k].to_numpy() for k in ("open", "high", "low", "close"))
        for z in S[a]:
            if not (z["tests"] >= 3 and z["tfs"] >= 2 and z["atr"]):
                continue
            i0 = idx.searchsorted(z["t"])
            for k in range(i0, min(i0 + 4, len(idx))):
                if O[k] > z["hi"] and L[k] <= z["hi"]:
                    if k < 24:
                        break
                    tg = z["hi"] + 15.0 if a == "XAU" else z["hi"] * 1.0065
                    br = z["lo"] - 0.5 * z["atr"]
                    out = None
                    if L[k] <= br:
                        out = "BREAK"
                    for j in range(k + 1, min(k + 49, len(idx))):
                        if out:
                            break
                        if L[j] <= br:
                            out = "BREAK"
                        elif H[j] >= tg:
                            out = "BOUNCE"
                    v = dup.asof(idx[k])
                    rows.append({"a": a, "t": idx[k], "out": out or "NONE", "s4": (C[k - 4] - z["hi"]) / z["atr"],
                                 "s24": (C[k - 24] - z["hi"]) / z["atr"], "strong5": z["tests"] >= 5, "trend": z["trend"],
                                 "daily": bool(v) if v == v and v is not None else None})
                    break
    df = pd.DataFrame(rows)
    df = df[df.out != "NONE"]
    df["b"] = (df.out == "BOUNCE").astype(int)
    dev, ho = df[df.t < SPLIT], df[df.t >= SPLIT]
    rep = {"n_dev": len(dev), "n_hold": len(ho), "bounce_dev": round(dev.b.mean() * 100, 1), "bounce_hold": round(ho.b.mean() * 100, 1)}
    for f in ("s4", "s24"):
        q = dev[f].quantile([1 / 3, 2 / 3]).tolist()
        cut = lambda x: "slow" if x <= q[0] else ("mid" if x <= q[1] else "fast")  # noqa: E731
        rep[f] = {"cuts": [round(c, 2) for c in q]}
        for nm, part in (("dev", dev), ("hold", ho)):
            g = part.assign(bk=part[f].map(cut)).groupby("bk").b.agg(["mean", "count"])
            rep[f][nm] = {k: [round(v["mean"] * 100, 1), int(v["count"])] for k, v in g.iterrows()}
    for f in ("strong5", "trend", "daily"):
        rep[f] = {}
        for nm, part in (("dev", dev), ("hold", ho)):
            g = part.groupby(f).b.agg(["mean", "count"])
            rep[f][nm] = {str(k): [round(v["mean"] * 100, 1), int(v["count"])] for k, v in g.iterrows()}
    rep["by_asset_hold"] = {a: round(g.b.mean() * 100, 1) for a, g in ho.groupby("a")}
    (Path(__file__).parent / "report.json").write_text(json.dumps(rep, indent=1) + "\n")
    print(json.dumps(rep, indent=1))


if __name__ == "__main__":
    main()
