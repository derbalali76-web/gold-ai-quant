#!/usr/bin/env python3
"""exits-0.4 (PREREG4.md): sell then buy back."""
import importlib.util, json, os, sys
from pathlib import Path
import pandas as pd
ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "backend")); sys.path.insert(0, str(ROOT / "ledger"))
def _m(n, p):
    s = importlib.util.spec_from_file_location(n, p); m = importlib.util.module_from_spec(s); s.loader.exec_module(m); return m
AR = _m("ar", ROOT / "research" / "account_rules" / "run.py")
AR.SYM.update({"XRP": "XRPUSDT", "BNB": "BNBUSDT", "DOGE": "DOGEUSDT"})
OS = _m("oursells", ROOT / "research" / "exits" / "oursells_ref.py")
VARS = {"BASE": (0, 0), "T24": (24, 0), "T24+P2": (24, 2.0), "T24+P3": (24, 3.0), "T24+P4": (24, 4.0)}


def plans(a, P):
    out = []
    for t in pd.date_range(AR.START, P["close"]["H1"][-1] - pd.Timedelta("4h"), freq="4h"):
        r = AR.at(P, t)
        if r is None:
            continue
        _, price, lv = r
        gap = 15.0 if a == "XAU" else price * 0.0065
        ss = [z for z in lv["supports"] if z.get("zone_high") is not None and z["zone_high"] <= price - gap]
        rr = [z for z in lv["resistances"] if z.get("zone_low") is not None and z["zone_low"] >= price + gap]
        if not ss or not rr:
            continue
        S = max(ss, key=lambda z: z["zone_high"]); R = min(rr, key=lambda z: z["zone_low"])
        if R["zone_low"] - price < price - S["zone_high"]:
            out.append({"t": t, "sell": R["zone_low"]})
    return out


def sim(a, bars, pl, v):
    tmax, pct = v
    op, done, eq, pk, dd = [], [], [], None, 0.0
    k = 0; cur = None; used = False
    for t, b in bars.iterrows():
        o, h, lo, c = b["open"], b["high"], b["low"], b["close"]
        while k < len(pl) and pl[k]["t"] <= t:
            cur, used = pl[k], False; k += 1
        keep = []
        for x in op:
            if x["tr"] is not None and h >= OS.trail(a, x["tr"], x["e"]):
                done.append(OS._pct(a, x["e"], max(OS.trail(a, x["tr"], x["e"]), o))); continue
            if pct and x["tr"] is None and h >= x["e"] * (1 + pct / 100):
                done.append(OS._pct(a, x["e"], max(x["e"] * (1 + pct / 100), o))); continue
            if x["tr"] is not None: x["tr"] = min(x["tr"], lo)
            elif lo <= OS.target(a, x["e"]): x["tr"] = lo
            if x["tr"] is not None and c >= OS.trail(a, x["tr"], x["e"]):
                done.append(OS._pct(a, x["e"], OS.trail(a, x["tr"], x["e"]))); continue
            x["n"] += 1
            if tmax and x["tr"] is None and x["n"] >= tmax:
                done.append(OS._pct(a, x["e"], c)); continue
            keep.append(x)
        op = keep
        if cur and not used and t - cur["t"] < pd.Timedelta("4h") and h >= cur["sell"]:
            e = max(cur["sell"], o)
            if not any(abs(x["e"] - e) < x["e"] - OS.target(a, x["e"]) for x in op):
                op.append({"e": e, "tr": None, "n": 0})
            used = True
        net = sum(done) + sum(OS._pct(a, x["e"], c) for x in op)
        eq.append(net); pk = net if pk is None else max(pk, net); dd = max(dd, pk - net)
    return {"net": round(eq[-1], 2) if eq else 0.0, "dd": round(dd, 2), "n": len(done) + len(op), "open": len(op)}, \
        pd.Series(eq, index=bars.index[:len(eq)])


def main():
    rep = {}; curves = {v: [] for v in VARS}
    for a in os.environ.get("ASSETS", "XAU,BTC,ETH,SOL,XRP,BNB,DOGE").split(","):
        P = AR.prep(a); pl = plans(a, P)
        bars = P["bars"]["H1"]; bars = bars[bars.index >= pl[0]["t"]]
        rep[a] = {}
        for v, f in VARS.items():
            r, s = sim(a, bars, pl, f); rep[a][v] = r; curves[v].append(s)
        print("S", a, len(pl), json.dumps(rep[a]), flush=True)
    tot = {}
    for v in VARS:
        s = pd.concat(curves[v], axis=1).ffill().fillna(0).sum(axis=1)
        tot[v] = {"net": round(float(s.iloc[-1]), 2), "dd": round(float((s.cummax() - s).max()), 2)}
    ok = [v for v in VARS if v != "BASE" and tot[v]["net"] > tot["BASE"]["net"] and tot[v]["dd"] < tot["BASE"]["dd"]]
    best = max(ok, key=lambda v: tot[v]["net"]) if ok else "BASE"
    print("STOTAL", json.dumps(tot)); print("SVERDICT", best, flush=True)
    Path(ROOT / "research" / "exits" / "sells_report.json").write_text(json.dumps({"assets": rep, "total": tot, "verdict": best}, indent=1))


main()
