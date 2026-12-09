#!/usr/bin/env python3
"""one-view-0.1 (PREREG.md, written before this ran)."""
import importlib.util, json, sys
from pathlib import Path
import pandas as pd
ROOT = Path(__file__).resolve().parents[2]
s = importlib.util.spec_from_file_location("ar", ROOT / "research" / "account_rules" / "run.py")
AR = importlib.util.module_from_spec(s); s.loader.exec_module(AR)
SPLIT = AR.SPLIT
FEE, GFEE = 0.00075, 1.0


def strong(z):
    return z.get("zone_low") is not None and z.get("zone_high") is not None and int(z.get("tests") or 0) >= 3 \
        and len(z.get("timeframes") or z.get("tfs") or []) >= 2


def net(a, buy, sell):  # % of buy, after both fees
    f = (2 * GFEE) if a == "XAU" else FEE * (buy + sell)
    return (sell - buy - f) / buy * 100


def long_trade(a, H, L, C, k, entry, tg, bad, n=48):
    """long from bar k (filled at entry): first of tg / bad; bad first inside the fill bar"""
    if L[k] <= bad:
        return "FAIL", net(a, entry, bad)
    for j in range(k + 1, min(k + n + 1, len(C))):
        if L[j] <= bad:
            return "FAIL", net(a, entry, bad)
        if H[j] >= tg:
            return "WIN", net(a, entry, tg)
    j = min(k + n, len(C) - 1)
    return "TIME", net(a, entry, C[j])


def short_trade(a, H, L, C, k, entry, tg, bad, n=48):
    """sell at entry, buy back at tg (below) or bad (above); result vs keeping = sell − buy back"""
    if H[k] >= bad:
        return "FAIL", net(a, bad, entry)
    for j in range(k + 1, min(k + n + 1, len(C))):
        if H[j] >= bad:
            return "FAIL", net(a, bad, entry)
        if L[j] <= tg:
            return "WIN", net(a, tg, entry)
    j = min(k + n, len(C) - 1)
    return "TIME", net(a, C[j], entry)


def main():
    rows = []
    for a in ["XAU", "BTC", "ETH", "SOL"]:
        P = AR.prep(a)
        h1 = P["bars"]["H1"]; idx = h1.index
        O, H, L, C = (h1[k].to_numpy() for k in ("open", "high", "low", "close"))
        d = h1["close"].resample("1D").last().dropna(); m = d.rolling(50).mean()
        up = (d > m) & (m > m.shift(10)); up.index = up.index + pd.Timedelta("1D")
        T = lambda p: 15.0 if a == "XAU" else p * 0.0065  # noqa: E731
        for t in pd.date_range(AR.START, P["close"]["H1"][-1] - pd.Timedelta("3D"), freq="4h"):
            r = AR.at(P, t)
            if r is None:
                continue
            _, price, lv = r
            atr = lv.get("atr_h1")
            if not atr:
                continue
            ss = [z for z in lv["supports"] if strong(z) and z["zone_high"] < price]
            rr = [z for z in lv["resistances"] if strong(z) and z["zone_low"] > price]
            S = max(ss, key=lambda z: z["zone_high"]) if ss else None
            R = min(rr, key=lambda z: z["zone_low"]) if rr else None
            if not S and not R:
                continue
            k = idx.searchsorted(t)
            if k >= len(idx) - 50:
                continue
            v = up.asof(idx[k]); dup = bool(v) if v == v and v is not None else None
            dS = (price - S["zone_high"]) / atr if S else 1e9
            dR = (R["zone_low"] - price) / atr if R else 1e9
            fc = ("DOWN" if dup is False else "UP") if (S and R and abs(dS - dR) < 0.25) else ("DOWN" if dS < dR else "UP")
            # accuracy
            acc = None
            for j in range(k, k + 48):
                hs = S is not None and L[j] <= S["zone_high"]; hr = R is not None and H[j] >= R["zone_low"]
                if hs or hr:
                    acc = (fc == "DOWN" and hs and not hr) or (fc == "UP" and hr and not hs)
                    break
            base = {"a": a, "t": idx[k], "fc": fc, "acc": acc, "dup": dup}
            e0 = O[k]
            if fc == "DOWN" and S:
                st = S["zone_high"]
                for j in range(k, k + 24):          # cash: limit buy at S.top
                    if L[j] <= st:
                        en = min(O[j], st)
                        for var, bad in (("BASE", S["zone_low"] - 0.5 * atr), ("BAL", st - T(st))):
                            o, p = long_trade(a, H, L, C, j, en, en + T(en), bad)
                            rows.append({**base, "role": "cash", "var": var, "out": o, "pct": p})
                        break
                # holder: sell now, buy back at S.top
                bad = e0 + (e0 - st); o, p = None, None
                for j in range(k, k + 24):
                    if H[j] >= bad:
                        o, p = "FAIL", net(a, bad, e0); break
                    if L[j] <= st:
                        o, p = "WIN", net(a, min(O[j], st), e0); break
                if o is None:
                    o, p = "TIME", net(a, C[k + 23], e0)
                for var in ("BASE", "BAL"):
                    rows.append({**base, "role": "holder", "var": var, "out": o, "pct": p})
            if fc == "UP" and R:
                rl = R["zone_low"]
                if rl > e0:
                    for var in ("BASE", "BAL"):
                        o, p = long_trade(a, H, L, C, k, e0, rl, e0 - (rl - e0))
                        rows.append({**base, "role": "cash", "var": var, "out": o, "pct": p})
                for j in range(k, k + 24):          # holder: sell at R.bottom, buy back −T
                    if H[j] >= rl:
                        en = max(O[j], rl)
                        for var, bad in (("BASE", R["zone_high"] + 0.5 * atr), ("BAL", rl + T(rl))):
                            o, p = short_trade(a, H, L, C, j, en, en - T(en), bad)
                            rows.append({**base, "role": "holder", "var": var, "out": o, "pct": p})
                        break
        print(a, len(rows), flush=True)
    df = pd.DataFrame(rows)
    df.to_pickle("/tmp/one_view_rows.pkl")
    rep = {}
    for nm, part in (("dev", df[df.t < SPLIT]), ("hold", df[df.t >= SPLIT])):
        weeks = max(1, (part.t.max() - part.t.min()).days / 7)
        r = {}
        for (fc, role, var), g in part.groupby(["fc", "role", "var"]):
            r[f"{fc}/{role}/{var}"] = {"n": len(g), "win": round((g.out == "WIN").mean() * 100, 1),
                                       "mean_net_pct": round(g.pct.mean(), 3), "per_week": round(len(g) / weeks / 4, 2),
                                       "by_asset": {a: [round(x.pct.mean(), 3), len(x)] for a, x in g.groupby("a")}}
        acc = part.drop_duplicates(["a", "t"]).dropna(subset=["acc"])
        r["accuracy"] = {fc: [round(g.acc.mean() * 100, 1), len(g)] for fc, g in acc.groupby("fc")}
        rep[nm] = r
    (Path(__file__).parent / "report.json").write_text(json.dumps(rep, indent=1) + "\n")
    print(json.dumps(rep, indent=1))


if __name__ == "__main__":
    main()
