#!/usr/bin/env python3
"""entry-0.1 (PREREG7.md): entry filters with the exit fixed to 48 h + 3 %."""
import json, os
from pathlib import Path
import pandas as pd
HERE = Path(__file__).resolve().parent
src = (HERE / "run.py").read_text().rsplit("\nmain()", 1)[0]
ns = {"__file__": str(HERE / "run.py"), "__name__": "exits_run"}
exec(compile(src, str(HERE / "run.py"), "exec"), ns)
AR, sim, plans = ns["AR"], ns["sim"], ns["plans"]
EXIT = (0, 0, 0, 48, 3.0)
ASSETS = os.environ.get("ASSETS", "XAU,BTC,ETH,SOL,XRP,BNB,DOGE").split(",")


def flags(h1, t):
    past = h1[h1.index < t]["close"]
    if len(past) < 200:
        return False, False
    d = past.resample("1D").last().dropna()
    d = d[d.index < t.normalize()]                       # finished days only
    d50 = len(d) >= 50 and d.iloc[-1] > d.iloc[-50:].mean()
    h200 = past.iloc[-1] > past.iloc[-200:].mean()
    return bool(d50), bool(h200)


FILT = {"ALL": lambda p: True, "DIP": lambda p: p["kind"] == "DIP", "D50": lambda p: p["d50"],
        "DIP+D50": lambda p: p["kind"] == "DIP" and p["d50"], "H200": lambda p: p["h200"],
        "DIP+H200": lambda p: p["kind"] == "DIP" and p["h200"]}
data = {}
for a in ASSETS:
    P = AR.prep(a); pl = plans(a, P); h1 = P["bars"]["H1"]
    for p in pl:
        p["d50"], p["h200"] = flags(h1, p["t"])
    bars = h1[h1.index >= pl[0]["t"]]
    data[a] = (bars, pl)
    print(a, len(pl), "plans", flush=True)


def run(part):
    res = {}
    for f, ok in FILT.items():
        curves, n, w = [], 0, 0
        for a in ASSETS:
            bars, pl = data[a]
            mid = bars.index[0] + (bars.index[-1] - bars.index[0]) / 2
            b = bars[bars.index < mid] if part == 1 else (bars[bars.index >= mid] if part == 2 else bars)
            r, s = sim(a, b, [p for p in pl if ok(p)], EXIT); curves.append(s); n += r["n"]; w += r["wins"]
        s = pd.concat(curves, axis=1).ffill().fillna(0).sum(axis=1)
        res[f] = {"net": round(float(s.iloc[-1]), 2), "dd": round(float((s.cummax() - s).max()), 2),
                  "win_rate": round(w / n, 3) if n else 0.0, "n": n}
    return res


first, second, full = run(1), run(2), run(0)
c = [f for f in FILT if f != "ALL" and first[f]["net"] > 0]
pick = None
if c:
    hi = [f for f in c if first[f]["win_rate"] >= 0.70]
    pick = min(hi, key=lambda f: (first[f]["dd"], -first[f]["net"])) if hi else max(c, key=lambda f: first[f]["net"])
ok = pick and second[pick]["net"] > 0 and second[pick]["net"] > second["ALL"]["net"] and second[pick]["n"] >= 300
out = {"first_half": first, "second_half": second, "full": full, "selected": pick,
       "verdict": pick if ok else "no filter passes; ALL stays"}
print(json.dumps(out, indent=1))
(HERE / "report7.json").write_text(json.dumps(out, indent=1))
