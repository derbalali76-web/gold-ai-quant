#!/usr/bin/env python3
"""exits-0.1 (PREREG.md)."""
import importlib.util, json, os, sys
from pathlib import Path
import pandas as pd
ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "backend"))
def _m(n, p):
    s = importlib.util.spec_from_file_location(n, p); m = importlib.util.module_from_spec(s); s.loader.exec_module(m); return m
AR = _m("ar", ROOT / "research" / "account_rules" / "run.py")
AR.SYM.update({"XRP": "XRPUSDT", "BNB": "BNBUSDT", "DOGE": "DOGEUSDT"})
sys.path.insert(0, str(ROOT / "ledger"))
OT = _m("ourtrades", ROOT / "research" / "exits" / "ourtrades_ref.py")
VARS = {"BASE": (0, 0, 0, 0, 0), "T24": (0, 0, 0, 24, 0), "T24+P1": (0, 0, 0, 24, 1.0), "T24+P1.5": (0, 0, 0, 24, 1.5),
        "T24+P2": (0, 0, 0, 24, 2.0), "T24+P3": (0, 0, 0, 24, 3.0)}


def plans(a, P):
    h1 = P["bars"]["H1"]; out = []
    for t in pd.date_range(AR.START, P["close"]["H1"][-1] - pd.Timedelta("4h"), freq="4h"):
        r = AR.at(P, t)
        if r is None:
            continue
        _, price, lv = r
        atr = lv.get("atr_h1") or 0
        gap = 15.0 if a == "XAU" else price * 0.0065
        ss = sorted([z for z in lv["supports"] if z.get("zone_high") is not None and z["zone_high"] <= price - gap],
                    key=lambda z: -z["zone_high"])
        rr = [z for z in lv["resistances"] if z.get("zone_low") is not None and z["zone_low"] >= price + gap]
        if not ss or not rr:
            continue
        S, R = ss[0], min(rr, key=lambda z: z["zone_low"])
        S2 = ss[1]["zone_low"] if len(ss) > 1 and ss[1].get("zone_low") is not None else S["zone_low"] - atr
        if price - S["zone_high"] <= R["zone_low"] - price:
            out.append({"t": t, "kind": "DIP", "buy": S["zone_high"], "stop": S2})
        else:
            out.append({"t": t, "kind": "NOW", "buy": price, "stop": S["zone_low"]})
    return out


def sim(a, bars, pl, v):
    stop_on, cap, pause, tmax, pct = v
    tgt = lambda e: OT.target(a, e)  # noqa: E731
    bad = (lambda e, c: c <= e - 15.0) if a == "XAU" else (lambda e, c: c <= e * (1 - 0.0065))
    op, done, eq, peak_eq, dd = [], [], [], None, 0.0
    k = 0; cur = None; used = False
    for t, b in bars.iterrows():
        o, h, lo, c = b["open"], b["high"], b["low"], b["close"]
        while k < len(pl) and pl[k]["t"] <= t:
            cur, used = pl[k], False; k += 1
        def can(e):
            if cap and len(op) >= 2: return False
            if pause and any(x["hurt"] for x in op): return False
            return not any(abs(x["e"] - e) < tgt(x["e"]) - x["e"] for x in op)
        if cur and not used and cur["kind"] == "NOW" and t - cur["t"] < pd.Timedelta("1h") and can(cur["buy"]):
            op.append({"e": cur["buy"], "stop": cur["stop"], "pk": None, "hurt": False, "n": 0}); used = True
        keep = []
        for x in op:
            if x["pk"] is not None and lo <= OT.trail(a, x["pk"], x["e"]):
                done.append(OT._pct(a, x["e"], min(OT.trail(a, x["pk"], x["e"]), o))); continue
            if pct and x["pk"] is None and lo <= x["e"] * (1 - pct / 100):      # exits-0.3: a % drawdown
                done.append(OT._pct(a, x["e"], min(x["e"] * (1 - pct / 100), o))); continue
            if stop_on and x["pk"] is None and lo <= x["stop"]:
                done.append(OT._pct(a, x["e"], min(x["stop"], o))); continue
            if x["pk"] is not None: x["pk"] = max(x["pk"], h)
            elif h >= tgt(x["e"]): x["pk"] = h
            if x["pk"] is not None and c <= OT.trail(a, x["pk"], x["e"]):
                done.append(OT._pct(a, x["e"], OT.trail(a, x["pk"], x["e"]))); continue
            x["n"] += 1                       # hours of an open market (gold: no weekend bars)
            if tmax and x["pk"] is None and x["n"] >= tmax:
                done.append(OT._pct(a, x["e"], c)); continue
            x["hurt"] = bad(x["e"], c); keep.append(x)
        op = keep
        if cur and not used and cur["kind"] == "DIP" and t - cur["t"] < pd.Timedelta("4h") and lo <= cur["buy"]:
            e = min(cur["buy"], o)
            if can(e):
                op.append({"e": e, "stop": cur["stop"], "pk": None, "hurt": False, "n": 0})
            used = True
        net = sum(done) + sum(OT._pct(a, x["e"], c) for x in op)
        eq.append(net); peak_eq = net if peak_eq is None else max(peak_eq, net); dd = max(dd, peak_eq - net)
    return {"net": round(eq[-1], 2) if eq else 0.0, "dd": round(dd, 2), "n": len(done) + len(op),
            "wins": sum(1 for p in done if p > 0), "open": len(op)}, pd.Series(eq, index=bars.index[:len(eq)])


def main():
    rep = {}; curves = {v: [] for v in VARS}
    for a in os.environ.get("ASSETS", "XAU,BTC,ETH,SOL,XRP,BNB,DOGE").split(","):
        P = AR.prep(a); pl = plans(a, P)
        bars = P["bars"]["H1"]; bars = bars[bars.index >= pl[0]["t"]]
        rep[a] = {}
        for v, f in VARS.items():
            r, s = sim(a, bars, pl, f); rep[a][v] = r; curves[v].append(s)
        print(a, len(pl), json.dumps(rep[a]), flush=True)
    tot = {}
    for v in VARS:
        s = pd.concat(curves[v], axis=1).ffill().fillna(0).sum(axis=1)
        tot[v] = {"net": round(float(s.iloc[-1]), 2), "dd": round(float((s.cummax() - s).max()), 2),
                  "better_assets": sum(1 for a in rep if rep[a][v]["net"] > rep[a]["BASE"]["net"])}
    ok = [v for v in VARS if v != "BASE" and tot[v]["net"] > tot["BASE"]["net"] and tot[v]["better_assets"] >= 5
          and tot[v]["dd"] <= tot["BASE"]["dd"]]
    best = max(ok, key=lambda v: tot[v]["net"]) if ok else "BASE"
    print("TOTAL", json.dumps(tot)); print("VERDICT", best, flush=True)
    Path(ROOT / "research" / "exits" / "report.json").write_text(json.dumps({"assets": rep, "total": tot, "verdict": best}, indent=1))


main()
