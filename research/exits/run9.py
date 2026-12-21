#!/usr/bin/env python3
"""entry-0.2 (PREREG9.md): entry filters with the exit fixed to record 1.0 (+0.65 % / −5 % / 48 h)."""
import json, os
from pathlib import Path
import pandas as pd
HERE = Path(__file__).resolve().parent
src = (HERE / "run.py").read_text().rsplit("\nmain()", 1)[0]
ns = {"__file__": str(HERE / "run.py"), "__name__": "exits_run"}
exec(compile(src, str(HERE / "run.py"), "exec"), ns)
AR, sim, plans = ns["AR"], ns["sim"], ns["plans"]
EXIT = (0, 0, 0, 48, 5.0)
ASSETS = os.environ.get("ASSETS", "XAU,BTC,ETH,SOL,XRP,BNB,DOGE").split(",")


def flags(h1, t):
    past = h1[h1.index < t]["close"]
    if len(past) < 300:
        return {}
    d = past.resample("1D").last().dropna(); d = d[d.index < t.normalize()]
    h4 = past.resample("4h").last().dropna(); h4 = h4[h4.index + pd.Timedelta("4h") <= t]
    f = {}
    f["d20"] = len(d) >= 20 and d.iloc[-1] > d.iloc[-20:].mean()
    f["d50"] = len(d) >= 50 and d.iloc[-1] > d.iloc[-50:].mean()
    m50 = d.rolling(50).mean().dropna()
    f["dup"] = len(m50) > 10 and m50.iloc[-1] > m50.iloc[-11]
    f["h4up"] = len(h4) >= 50 and h4.iloc[-1] > h4.iloc[-50:].mean()
    return {k: bool(v) for k, v in f.items()}


FILT = {"ALL": lambda p: True, "D20": lambda p: p.get("d20", False), "DUP": lambda p: p.get("dup", False),
        "H4UP": lambda p: p.get("h4up", False), "D20+H4": lambda p: p.get("d20", False) and p.get("h4up", False),
        "DUP+DIP": lambda p: p.get("dup", False) and p["kind"] == "DIP", "D50": lambda p: p.get("d50", False)}
data = {}
for a in ASSETS:
    P = AR.prep(a); pl = plans(a, P); h1 = P["bars"]["H1"]
    for p in pl:
        p.update(flags(h1, p["t"]))
    data[a] = (h1[h1.index >= pl[0]["t"]], pl)
    print(a, len(pl), "plans", flush=True)


def run(part):
    res = {}
    for f, ok in FILT.items():
        curves, n, w, per = [], 0, 0, {}
        for a in ASSETS:
            bars, pl = data[a]
            mid = bars.index[0] + (bars.index[-1] - bars.index[0]) / 2
            b = bars[bars.index < mid] if part == 1 else (bars[bars.index >= mid] if part == 2 else bars)
            r, s = sim(a, b, [p for p in pl if ok(p)], EXIT); curves.append(s); n += r["n"]; w += r["wins"]; per[a] = r["net"]
        s = pd.concat(curves, axis=1).ffill().fillna(0).sum(axis=1)
        res[f] = {"net": round(float(s.iloc[-1]), 2), "dd": round(float((s.cummax() - s).max()), 2),
                  "win_rate": round(w / n, 3) if n else 0.0, "n": n, "assets_pos": sum(1 for x in per.values() if x > 0),
                  "per_asset": per}
    return res


first, second, full = run(1), run(2), run(0)
order = sorted([f for f in FILT if f != "ALL" and first[f]["net"] > 0], key=lambda f: (-first[f]["net"], first[f]["dd"]))
pick = next((f for f in order if f != "D50"), None)
ok = bool(pick) and second[pick]["net"] > 0 and second[pick]["net"] > second["ALL"]["net"] and second[pick]["n"] >= 300 \
    and second[pick]["assets_pos"] >= 4
out = {"ranked_first_half": order, "selected": pick, "verdict": pick if ok else "no filter passes; ALL stays",
       "first_half": first, "second_half": second, "full": full}
(HERE / "report9.json").write_text(json.dumps(out, indent=1))
print(json.dumps({k: out[k] for k in ("ranked_first_half", "selected", "verdict")}, indent=1))
for f in FILT:
    print(f, "1st", {k: first[f][k] for k in ("net", "dd", "win_rate", "n", "assets_pos")},
          "2nd", {k: second[f][k] for k in ("net", "dd", "win_rate", "n", "assets_pos")},
          "full", {k: full[f][k] for k in ("net", "dd", "win_rate", "n")}, flush=True)
