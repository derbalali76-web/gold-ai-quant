#!/usr/bin/env python3
"""redecide-0.1 (PREREG.md)."""
import importlib.util, json, sys
from pathlib import Path
import pandas as pd
ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "backend"))
from goldquant.outlook import horizon_levels, daily_features  # noqa: E402
s = importlib.util.spec_from_file_location("ar", ROOT / "research" / "account_rules" / "run.py")
AR = importlib.util.module_from_spec(s); s.loader.exec_module(AR)
SPLIT = pd.Timestamp("2026-06-01T00:00:00Z"); WIN = {"WEEK": 7, "MONTH": 30}


def forecast(hist, px, atr, hz, up):
    lv = horizon_levels(hist, px, hz)
    ss = [z for z in lv["supports"] if z["zone_high"] <= px - 0.5 * atr]
    rr = [z for z in lv["resistances"] if z["zone_low"] >= px + 0.5 * atr]
    if not ss or not rr:
        return None
    S = max(z["zone_high"] for z in ss); R = min(z["zone_low"] for z in rr)
    dS, dR = (px - S) / atr, (R - px) / atr
    f = ("R" if up else "S") if abs(dS - dR) < 0.25 else ("S" if dS < dR else "R")
    return f, S, R


def first(H, L, k0, k1, S, R):
    for j in range(k0, k1):
        hs, hr = L[j] <= S, H[j] >= R
        if hs or hr:
            return (None if (hs and hr) else ("S" if hs else "R")), j
    return None, None


def main():
    rows = []
    for a in ["XAU", "BTC", "ETH", "SOL"]:
        P = AR.prep(a); h1 = P["bars"]["H1"]; idx = h1.index
        H, L, C = h1["high"].to_numpy(), h1["low"].to_numpy(), h1["close"].to_numpy()
        D = h1.resample("1D").agg(AR.AGG).dropna()
        dm = D["close"].rolling(50).mean(); dup = (D["close"] > dm) & (dm > dm.shift(10)); datr = daily_features(D)["atr20"]
        for day in D.index[D.index >= AR.START]:
            t = day + pd.Timedelta("1D"); hist = D[D.index <= day]
            if len(hist) < 300 or t + pd.Timedelta(days=31) > idx[-1]:
                continue
            px, at = float(hist["close"].iloc[-1]), float(datr.loc[day])
            if not at > 0:
                continue
            for hz in ("WEEK", "MONTH"):
                fc = forecast(hist, px, at, hz, bool(dup.loc[day]))
                if fc is None:
                    continue
                f, S, R = fc
                k0, k1 = idx.searchsorted(t), idx.searchsorted(t + pd.Timedelta(days=WIN[hz]))
                out, j = first(H, L, k0, k1, S, R)
                if out is None or out == f:
                    continue                      # only failed forecasts break their other level
                tb = idx[j]; pb = float(C[j])
                # break forecast: same daily history (previous close), price at the break
                nb = forecast(hist, pb, at, hz, bool(dup.loc[day]))
                rb = None
                if nb is not None:
                    fb, Sb, Rb = nb
                    ob, _ = first(H, L, j + 1, idx.searchsorted(tb + pd.Timedelta(days=WIN[hz])), Sb, Rb)
                    rb = None if ob is None else (ob == fb)
                # next daily forecast after the break
                nd = (tb.normalize())             # the day of the break; its close decides next
                rn = None
                if nd in D.index:
                    h2 = D[D.index <= nd]; px2 = float(h2["close"].iloc[-1]); at2 = float(datr.loc[nd])
                    n2 = forecast(h2, px2, at2, hz, bool(dup.loc[nd])) if at2 > 0 else None
                    if n2 is not None:
                        f2, S2, R2 = n2; t2 = nd + pd.Timedelta("1D")
                        o2, _ = first(H, L, idx.searchsorted(t2), idx.searchsorted(t2 + pd.Timedelta(days=WIN[hz])), S2, R2)
                        rn = None if o2 is None else (o2 == f2)
                rows.append({"a": a, "hz": hz, "t": tb, "break_ok": rb, "next_ok": rn,
                             "hours_earlier": (nd + pd.Timedelta("1D") - tb).total_seconds() / 3600})
        print(a, len(rows), flush=True)
    df = pd.DataFrame(rows)
    rep = {}
    for hz, g in df.groupby("hz"):
        r = {}
        for part, m in (("dev", g.t < SPLIT), ("hold", g.t >= SPLIT)):
            x = g[m]; b = x.break_ok.dropna(); n = x.next_ok.dropna()
            r[part] = {"n_break": len(b), "break_acc": round(float(b.mean()) * 100, 1) if len(b) else None,
                       "n_next": len(n), "next_acc": round(float(n.mean()) * 100, 1) if len(n) else None,
                       "median_hours_earlier": round(float(x.hours_earlier.median()), 1) if len(x) else None}
        r["adopt"] = all(r[p]["break_acc"] is not None and r[p]["next_acc"] is not None and
                         r[p]["break_acc"] >= r[p]["next_acc"] - 1 for p in ("dev", "hold")) and \
            (r["dev"]["n_break"] + r["hold"]["n_break"]) >= 100
        rep[hz] = r
        print(hz, json.dumps(r), flush=True)
    (Path(__file__).parent / "report.json").write_text(json.dumps(rep, indent=1) + "\n")


if __name__ == "__main__":
    main()
