#!/usr/bin/env python3
"""gold-alts-0.1 (PREREG10.md)."""
import json
from pathlib import Path
import pandas as pd
HERE = Path(__file__).resolve().parent
src = (HERE / "run.py").read_text().rsplit("\nmain()", 1)[0]
ns = {"__file__": str(HERE / "run.py"), "__name__": "exits_run"}
exec(compile(src, str(HERE / "run.py"), "exec"), ns)
AR, OT, plans, sim0 = ns["AR"], ns["OT"], ns["plans"], ns["sim"]


def atr_series(h1):
    tr = pd.concat([h1["high"] - h1["low"], (h1["high"] - h1["close"].shift()).abs(),
                    (h1["low"] - h1["close"].shift()).abs()], axis=1).max(axis=1)
    return tr.rolling(14).mean().shift(1)          # known before the bar opens


def sim_atr(a, bars, pl, A, B, atr, T=48):
    gap = lambda e: e * 0.0065  # noqa: E731  entry spacing as today
    op, done, eq = [], [], []
    k = 0; cur = None; used = False
    for t, b in bars.iterrows():
        o, h, lo, c = b["open"], b["high"], b["low"], b["close"]
        while k < len(pl) and pl[k]["t"] <= t:
            cur, used = pl[k], False; k += 1
        x_atr = atr.get(t)
        def new(e):
            if x_atr is None or not x_atr == x_atr or x_atr <= 0: return None
            return {"e": e, "tg": e + A * x_atr, "st": e - B * x_atr, "pk": None, "n": 0}
        can = lambda e: not any(abs(x["e"] - e) < gap(x["e"]) for x in op)  # noqa: E731
        if cur and not used and cur["kind"] == "NOW" and t - cur["t"] < pd.Timedelta("1h") and can(cur["buy"]):
            n = new(cur["buy"]); used = True
            if n: op.append(n)
        keep = []
        for x in op:
            tr = lambda pk: max(pk * 0.996, x["tg"])  # noqa: E731
            if x["pk"] is not None and lo <= tr(x["pk"]):
                done.append(OT._pct(a, x["e"], min(tr(x["pk"]), o))); continue
            if x["pk"] is None and lo <= x["st"]:
                done.append(OT._pct(a, x["e"], min(x["st"], o))); continue
            if x["pk"] is not None: x["pk"] = max(x["pk"], h)
            elif h >= x["tg"]: x["pk"] = h
            if x["pk"] is not None and c <= tr(x["pk"]):
                done.append(OT._pct(a, x["e"], tr(x["pk"]))); continue
            x["n"] += 1
            if x["pk"] is None and x["n"] >= T:
                done.append(OT._pct(a, x["e"], c)); continue
            keep.append(x)
        op = keep
        if cur and not used and cur["kind"] == "DIP" and t - cur["t"] < pd.Timedelta("4h") and lo <= cur["buy"]:
            e = min(cur["buy"], o)
            if can(e):
                n = new(e)
                if n: op.append(n)
            used = True
        eq.append(sum(done) + sum(OT._pct(a, x["e"], c) for x in op))
    return ({"net": round(eq[-1], 2) if eq else 0.0, "n": len(done) + len(op), "wins": sum(1 for p in done if p > 0)},
            pd.Series(eq, index=bars.index[:len(eq)]))


data = {}
for a in ("XAU", "SOL", "XRP", "DOGE", "BNB"):
    P = AR.prep(a); pl = plans(a, P); h1 = P["bars"]["H1"]
    data[a] = (h1[h1.index >= pl[0]["t"]], pl, atr_series(h1).to_dict())
    print(a, len(pl), flush=True)


def part_of(bars, part):
    mid = bars.index[0] + (bars.index[-1] - bars.index[0]) / 2
    return bars[bars.index < mid] if part == 1 else (bars[bars.index >= mid] if part == 2 else bars)


def agg(rs):
    s = pd.concat([x[1] for x in rs.values()], axis=1).ffill().fillna(0).sum(axis=1)
    n = sum(x[0]["n"] for x in rs.values()); w = sum(x[0]["wins"] for x in rs.values())
    return {"net": round(float(s.iloc[-1]), 2), "dd": round(float((s.cummax() - s).max()), 2),
            "win_rate": round(w / n, 3) if n else 0.0, "n": n,
            "assets_pos": sum(1 for x in rs.values() if x[0]["net"] > 0), "per_asset": {a: x[0]["net"] for a, x in rs.items()}}


out = {"gold": {}}
for part, name in ((1, "first"), (2, "second"), (0, "full")):
    bars, pl, _ = data["XAU"]
    out["gold"][name] = agg({"XAU": sim0("XAU", part_of(bars, part), pl, (0, 0, 0, 48, 5.0))})
out["gold"]["pass"] = out["gold"]["first"]["net"] > 0 and out["gold"]["second"]["net"] > 0
ALTS = ("SOL", "XRP", "DOGE", "BNB")
VARS = {"CURRENT": None}
for A in (1, 2, 3):
    for B in (3, 6, 10):
        VARS[f"A{A}+B{B}"] = (A, B)
alts = {}
for part, name in ((1, "first"), (2, "second"), (0, "full")):
    alts[name] = {}
    for v, ab in VARS.items():
        rs = {}
        for a in ALTS:
            bars, pl, atr = data[a]; b = part_of(bars, part)
            rs[a] = sim0(a, b, pl, (0, 0, 0, 48, 5.0)) if ab is None else sim_atr(a, b, pl, ab[0], ab[1], atr)
        alts[name][v] = agg(rs)
cand = [v for v in VARS if v != "CURRENT" and alts["first"][v]["net"] > 0]
pick = max(cand, key=lambda v: (alts["first"][v]["net"], -alts["first"][v]["dd"])) if cand else None
s2 = alts["second"].get(pick) if pick else None
ok = bool(pick) and s2["net"] > 0 and s2["net"] > alts["second"]["CURRENT"]["net"] and s2["assets_pos"] >= 3 and s2["n"] >= 300
out["alts"] = {"selected": pick, "verdict": pick if ok else "no rule passes for the alts", **alts}
(HERE / "report10.json").write_text(json.dumps(out, indent=1))
print("GOLD", json.dumps(out["gold"], indent=1))
print("ALTS selected", pick, "verdict", out["alts"]["verdict"])
for v in VARS:
    print(v, *[f"{p}: net {alts[p][v]['net']} dd {alts[p][v]['dd']} win {alts[p][v]['win_rate']} n {alts[p][v]['n']} pos {alts[p][v]['assets_pos']}" for p in ("first", "second", "full")], sep=" | ", flush=True)
