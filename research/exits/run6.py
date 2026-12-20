#!/usr/bin/env python3
"""exits-0.6 (PREREG6.md): grid of T x P, selection on first half, verification on second half."""
import json, os, sys
from pathlib import Path
import pandas as pd
HERE = Path(__file__).resolve().parent
src = (HERE / "run.py").read_text().rsplit("\nmain()", 1)[0]
ns = {"__file__": str(HERE / "run.py"), "__name__": "exits_run"}
exec(compile(src, str(HERE / "run.py"), "exec"), ns)
AR, OT, sim, plans = ns["AR"], ns["OT"], ns["sim"], ns["plans"]
VARS = {"BASE": (0, 0, 0, 0, 0)}
for T in (0, 24, 48, 72):
    for P in (0, 3, 5, 7):
        if T == 0 and P == 0:
            continue
        VARS[f"T{T}+P{P}"] = (0, 0, 0, T, float(P))
ASSETS = os.environ.get("ASSETS", "XAU,BTC,ETH,SOL,XRP,BNB,DOGE").split(",")
data = {}
for a in ASSETS:
    P = AR.prep(a); pl = plans(a, P)
    bars = P["bars"]["H1"]; bars = bars[bars.index >= pl[0]["t"]]
    data[a] = (bars, pl)
def run(part):
    res = {}
    for v, f in VARS.items():
        curves, rows = [], {}
        for a in ASSETS:
            bars, pl = data[a]
            mid = bars.index[0] + (bars.index[-1] - bars.index[0]) / 2
            b = bars[bars.index < mid] if part == 1 else (bars[bars.index >= mid] if part == 2 else bars)
            r, s = sim(a, b, pl, VARS[v]); rows[a] = r; curves.append(s)
        s = pd.concat(curves, axis=1).ffill().fillna(0).sum(axis=1)
        n = sum(r["n"] for r in rows.values()); w = sum(r["wins"] for r in rows.values())
        res[v] = {"net": round(float(s.iloc[-1]), 2), "dd": round(float((s.cummax() - s).max()), 2),
                  "win_rate": round(w / n, 3) if n else 0.0, "n": n}
    return res
first, second = run(1), run(2)
full = run(0)
cands = [v for v in VARS if v != "BASE" and first[v]["net"] > 0]
if cands:
    hi = [v for v in cands if first[v]["win_rate"] >= 0.70]
    pick = min(hi, key=lambda v: (first[v]["dd"], -first[v]["net"])) if hi else max(cands, key=lambda v: (first[v]["net"], first[v]["net"]))
    ok = second[pick]["net"] > 0 and second[pick]["net"] > second["BASE"]["net"]
    verdict = pick if ok else "no rule passes; BASE stays"
else:
    pick, verdict = None, "no rule passes; BASE stays"
out = {"first_half": first, "second_half": second, "full": full, "selected": pick, "verdict": verdict}
print(json.dumps(out, indent=1, ensure_ascii=False))
(HERE / "report6.json").write_text(json.dumps(out, indent=1, ensure_ascii=False))
