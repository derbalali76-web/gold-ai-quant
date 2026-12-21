#!/usr/bin/env python3
"""exits-0.8 (PREREG8.md): target K x stop P x time T, selection on the first half, verification on the second."""
import json, os
from pathlib import Path
import pandas as pd
HERE = Path(__file__).resolve().parent
src = (HERE / "run.py").read_text().rsplit("\nmain()", 1)[0]
ns = {"__file__": str(HERE / "run.py"), "__name__": "exits_run"}
exec(compile(src, str(HERE / "run.py"), "exec"), ns)
AR, OT, plans = ns["AR"], ns["OT"], ns["plans"]


def sim(a, bars, pl, K, P, T):
    gap = (lambda e: 15.0) if a == "XAU" else (lambda e: e * 0.0065)
    tgt = lambda e: e + K * gap(e)  # noqa: E731
    trail = lambda pk, e: max(pk - 8.0 if a == "XAU" else pk * 0.996, tgt(e))  # noqa: E731
    op, done, eq = [], [], []
    k = 0; cur = None; used = False
    for t, b in bars.iterrows():
        o, h, lo, c = b["open"], b["high"], b["low"], b["close"]
        while k < len(pl) and pl[k]["t"] <= t:
            cur, used = pl[k], False; k += 1
        can = lambda e: not any(abs(x["e"] - e) < gap(x["e"]) for x in op)  # noqa: E731
        if cur and not used and cur["kind"] == "NOW" and t - cur["t"] < pd.Timedelta("1h") and can(cur["buy"]):
            op.append({"e": cur["buy"], "pk": None, "n": 0}); used = True
        keep = []
        for x in op:
            if x["pk"] is not None and lo <= trail(x["pk"], x["e"]):
                done.append(OT._pct(a, x["e"], min(trail(x["pk"], x["e"]), o))); continue
            if x["pk"] is None and lo <= x["e"] * (1 - P / 100):
                done.append(OT._pct(a, x["e"], min(x["e"] * (1 - P / 100), o))); continue
            if x["pk"] is not None: x["pk"] = max(x["pk"], h)
            elif h >= tgt(x["e"]): x["pk"] = h
            if x["pk"] is not None and c <= trail(x["pk"], x["e"]):
                done.append(OT._pct(a, x["e"], trail(x["pk"], x["e"]))); continue
            x["n"] += 1
            if x["pk"] is None and x["n"] >= T:
                done.append(OT._pct(a, x["e"], c)); continue
            keep.append(x)
        op = keep
        if cur and not used and cur["kind"] == "DIP" and t - cur["t"] < pd.Timedelta("4h") and lo <= cur["buy"]:
            e = min(cur["buy"], o)
            if can(e): op.append({"e": e, "pk": None, "n": 0})
            used = True
        eq.append(sum(done) + sum(OT._pct(a, x["e"], c) for x in op))
    return ({"net": round(eq[-1], 2) if eq else 0.0, "n": len(done) + len(op), "wins": sum(1 for p in done if p > 0)},
            pd.Series(eq, index=bars.index[:len(eq)]))


VARS = {"CURRENT": (1, 5.0, 48)}
for K in (1, 2, 3, 4):
    for P in (1.5, 2.0, 3.0, 5.0):
        for T in (48, 96):
            VARS[f"K{K}+P{P:g}+T{T}"] = (K, P, T)
ASSETS = os.environ.get("ASSETS", "XAU,BTC,ETH,SOL,XRP,BNB,DOGE").split(",")
data = {}
for a in ASSETS:
    Pp = AR.prep(a); pl = plans(a, Pp)
    bars = Pp["bars"]["H1"]; data[a] = (bars[bars.index >= pl[0]["t"]], pl)
    print(a, len(pl), flush=True)


def run(part):
    res = {}
    for v, (K, P, T) in VARS.items():
        curves, per = [], {}
        nn = ww = 0
        for a in ASSETS:
            bars, pl = data[a]
            mid = bars.index[0] + (bars.index[-1] - bars.index[0]) / 2
            b = bars[bars.index < mid] if part == 1 else (bars[bars.index >= mid] if part == 2 else bars)
            r, s = sim(a, b, pl, K, P, T); per[a] = r["net"]; curves.append(s); nn += r["n"]; ww += r["wins"]
        s = pd.concat(curves, axis=1).ffill().fillna(0).sum(axis=1)
        res[v] = {"net": round(float(s.iloc[-1]), 2), "dd": round(float((s.cummax() - s).max()), 2),
                  "win_rate": round(ww / nn, 3) if nn else 0.0, "n": nn, "assets_pos": sum(1 for x in per.values() if x > 0),
                  "per_asset": per}
    return res


first, second, full = run(1), run(2), run(0)
cands = [v for v in VARS if v != "CURRENT" and first[v]["net"] > 0]
pick = max(cands, key=lambda v: (first[v]["net"], -first[v]["dd"])) if cands else None
ok = bool(pick) and second[pick]["net"] > 0 and second[pick]["net"] > second["CURRENT"]["net"] and second[pick]["assets_pos"] >= 4
out = {"selected": pick, "verdict": pick if ok else "no rule passes; record 1.0 stays",
       "first_half": first, "second_half": second, "full": full}
(HERE / "report8.json").write_text(json.dumps(out, indent=1, ensure_ascii=False))
top = sorted(VARS, key=lambda v: -full[v]["net"])[:8]
print(json.dumps({"selected": pick, "verdict": out["verdict"],
                  "top_full": {v: {k: full[v][k] for k in ("net", "dd", "win_rate", "n", "assets_pos")} for v in top},
                  "current": {p: {k: r["CURRENT"][k] for k in ("net", "dd", "win_rate", "n")} for p, r in
                              (("first", first), ("second", second), ("full", full))},
                  "pick_halves": {p: (r[pick] if pick else None) for p, r in (("first", first), ("second", second))}},
                 indent=1, ensure_ascii=False))
