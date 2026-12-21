#!/usr/bin/env python3
"""wide-0.1 (PREREG.md): families of simple long-only rules on H1 bars, all assets, halves, fees."""
import importlib.util, json, sys
from pathlib import Path
import numpy as np
import pandas as pd
ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "backend"))
s = importlib.util.spec_from_file_location("ar", ROOT / "research" / "account_rules" / "run.py")
AR = importlib.util.module_from_spec(s); s.loader.exec_module(AR)
AR.SYM.update({"XRP": "XRPUSDT", "BNB": "BNBUSDT", "DOGE": "DOGEUSDT"})
FEE = {"XAU": 0.0005, "BTC": 0.0016, "ETH": 0.0016, "SOL": 0.0022, "XRP": 0.0022, "BNB": 0.0016, "DOGE": 0.0022}
GROUPS = {"GOLD": ["XAU"], "MAJORS": ["BTC", "ETH"], "ALTS": ["SOL", "XRP", "DOGE", "BNB"]}


def h1_of(a):
    if a == "XAU":
        return AR.load(a)["H1"]
    return AR.CS.load_bars(ROOT / "market_data", AR.SYM[a], "1h")[["open", "high", "low", "close"]]


def rsi2(c):
    d = c.diff(); up = d.clip(lower=0).ewm(alpha=0.5).mean(); dn = (-d.clip(upper=0)).ewm(alpha=0.5).mean()
    return 100 - 100 / (1 + up / dn.replace(0, np.nan))


def bar_positions(df, rule):
    """Signal on finished bars of df (daily or 4h); returns a boolean 'want long' series, aligned to df.index."""
    c = df["close"]; kind = rule[0]
    if kind == "TREND":
        return c > c.rolling(rule[1]).mean()
    if kind == "CROSS":
        return c.rolling(rule[1]).mean() > c.rolling(rule[2]).mean()
    if kind == "DONCH":
        hi = c.rolling(rule[1]).max().shift(1); lo = c.rolling(rule[2]).min().shift(1)
        st = pd.Series(np.nan, index=c.index); st[c > hi] = 1; st[c < lo] = 0
        return st.ffill().fillna(0).astype(bool)
    if kind == "RSI2":
        r = rsi2(c); up = c > c.rolling(100).mean(); pos = []; on = False; age = 0
        for i in range(len(c)):
            if on:
                age += 1
                if r.iloc[i] > 70 or age >= 5: on = False
            elif up.iloc[i] and r.iloc[i] < rule[1]:
                on, age = True, 0
            pos.append(on)
        return pd.Series(pos, index=c.index)
    if kind == "VOLLOW":
        v = c.pct_change().rolling(20).std(); med = v.rolling(250, min_periods=120).median()
        return (c > c.rolling(50).mean()) & (v < med)
    raise ValueError(rule)


def trades_from_bars(h1, df, want, step):
    """Enter/exit at the H1 open after the bar of df that changed the signal closes."""
    out = []; entry = None
    chg = want.astype(int).diff().fillna(0)
    for t, v in chg.items():
        if v == 0: continue
        at = h1.index.searchsorted(t + step)
        if at >= len(h1): break
        px = h1["open"].iloc[at]
        if v > 0 and entry is None: entry = (h1.index[at], px)
        elif v < 0 and entry is not None: out.append((entry[0], entry[1], h1.index[at], px)); entry = None
    if entry is not None: out.append((entry[0], entry[1], h1.index[-1], h1["close"].iloc[-1]))
    return out


def trades_hourly(h1, d1, rule):
    c = h1["close"]; out = []
    up = (d1["close"] > d1["close"].rolling(100 if rule[0] == "DROP" else 50).mean())
    upH = up.reindex(c.index, method="ffill").shift(24).fillna(False)   # finished days only
    if rule[0] == "DROP":
        r24 = c.pct_change(24); sd = c.pct_change().rolling(720).std() * np.sqrt(24)
        sig = (r24 < -rule[1] * sd) & upH; H = rule[2]; i = 0; idx = np.where(sig.values)[0]; last = -1
        for j in idx:
            if j <= last or j + 1 + H >= len(c): continue
            out.append((c.index[j + 1], h1["open"].iloc[j + 1], c.index[j + 1 + H], h1["open"].iloc[j + 1 + H])); last = j + H
    else:  # BREAKH
        dh = d1["high"].reindex(c.index, method="ffill").shift(24)
        sig = (c > dh) & upH; day = c.index.normalize(); last_day = None
        for j in np.where(sig.values)[0]:
            if day[j] == last_day or j + 1 >= len(c): continue
            same = np.where(day == day[j])[0]; end = same[-1]
            if end <= j: continue
            out.append((c.index[j + 1], h1["open"].iloc[j + 1], c.index[end], c.iloc[end])); last_day = day[j]
    return out


RULES = [("TREND", n) for n in (20, 50, 100, 200)] + [("CROSS", f, s) for f, s in ((10, 50), (20, 100), (50, 200))] + \
        [("DONCH", n, m) for n, m in ((20, 10), (55, 20), (100, 50))] + [("RSI2", l) for l in (5, 10, 20)] + \
        [("DROP", z, h) for z in (2, 3) for h in (24, 72)] + [("BREAKH",), ("VOLLOW", 50)] + \
        [("4H", ("TREND", n)) for n in (50, 100, 200)] + [("4H", ("DONCH", 20, 10)), ("4H", ("DONCH", 55, 20)), ("4H", ("RSI2", 10))]
name = lambda r: "4H-" + name(r[1]) if r[0] == "4H" else "-".join(str(x) for x in r)  # noqa: E731


def pct(a, b, s): return (s * (1 - FEE[a] / 2) / (b * (1 + FEE[a] / 2)) - 1) * 100


res = {}
for a in ("XAU", "BTC", "ETH", "SOL", "XRP", "BNB", "DOGE"):
    h1 = h1_of(a).sort_index(); h1 = h1[~h1.index.duplicated()]
    d1 = h1.resample("1D").agg(AR.AGG).dropna(); h4 = h1.resample("4h").agg(AR.AGG).dropna()
    mid = h1.index[0] + (h1.index[-1] - h1.index[0]) / 2
    res[a] = {"span": [str(h1.index[0]), str(h1.index[-1])]}
    bh = {p: pct(a, x["open"].iloc[0], x["close"].iloc[-1]) for p, x in (("first", h1[h1.index < mid]), ("second", h1[h1.index >= mid]))}
    res[a]["BUYHOLD"] = {p: {"net": round(v, 2), "n": 1, "dd": None} for p, v in bh.items()}
    for r in RULES:
        if r[0] in ("DROP", "BREAKH"): tr = trades_hourly(h1, d1, r)
        elif r[0] == "4H": tr = trades_from_bars(h1, h4, bar_positions(h4, r[1]), pd.Timedelta("4h"))
        else: tr = trades_from_bars(h1, d1, bar_positions(d1, r), pd.Timedelta("1D"))
        res[a][name(r)] = {}
        for p in ("first", "second"):
            sel = [x for x in tr if (x[0] < mid) == (p == "first")]
            ps = [pct(a, x[1], x[3]) for x in sel]; eq = np.cumsum(ps) if ps else np.array([0.0])
            res[a][name(r)][p] = {"net": round(float(sum(ps)), 2), "n": len(ps), "win": round(float(np.mean([x > 0 for x in ps])), 3) if ps else 0,
                                  "dd": round(float((np.maximum.accumulate(eq) - eq).max()), 2)}
    print(a, res[a]["span"], flush=True)
out = {"assets": res, "groups": {}}
for g, A in GROUPS.items():
    def tot(rn, p): return sum(res[a][rn][p]["net"] for a in A)
    ok1 = [name(r) for r in RULES if all(res[a][name(r)]["first"]["n"] >= 20 for a in A)]
    pick = max(ok1, key=lambda rn: (tot(rn, "first"), -max(res[a][rn]["first"]["dd"] for a in A))) if ok1 else None
    v = None
    if pick:
        n2 = tot(pick, "second"); pos = sum(1 for a in A if res[a][pick]["second"]["net"] > 0)
        bh2 = sum(res[a]["BUYHOLD"]["second"]["net"] for a in A); dd2 = max(res[a][pick]["second"]["dd"] for a in A)
        enough = all(res[a][pick]["second"]["n"] >= 20 for a in A)
        v = n2 > 0 and pos > len(A) / 2 and enough and (n2 > bh2 or dd2 <= abs(bh2) / 2)
    top = sorted(ok1, key=lambda rn: -tot(rn, "first"))[:6]
    out["groups"][g] = {"selected": pick, "pass": bool(v),
                        "pick_first": tot(pick, "first") if pick else None, "pick_second": tot(pick, "second") if pick else None,
                        "buyhold": {p: round(sum(res[a]["BUYHOLD"][p]["net"] for a in A), 2) for p in ("first", "second")},
                        "top_first": {rn: [round(tot(rn, "first"), 1), round(tot(rn, "second"), 1)] for rn in top},
                        "both_halves_positive": [rn for rn in ok1 if tot(rn, "first") > 0 and tot(rn, "second") > 0]}
(Path(__file__).resolve().parent / "report.json").write_text(json.dumps(out, indent=1))
print(json.dumps(out["groups"], indent=1))
for g, A in GROUPS.items():
    if out["groups"][g]["selected"]:
        rn = out["groups"][g]["selected"]
        for a in A: print(g, a, rn, res[a][rn])
