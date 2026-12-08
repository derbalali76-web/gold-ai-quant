#!/usr/bin/env python3
"""nostop-0.1 (PREREG.md, written before this ran)."""
import importlib.util, json, sys
from pathlib import Path
import pandas as pd
ROOT = Path(__file__).resolve().parents[2]
s = importlib.util.spec_from_file_location("ss", ROOT / "research" / "support_scalp" / "run.py")
SS = importlib.util.module_from_spec(s); s.loader.exec_module(SS)
AR, PF = SS.AR, SS.AR.PF
START, SPLIT = AR.START, AR.SPLIT


def daily_down(h1):
    d = h1["close"].resample("1D").last().dropna()
    m = d.rolling(20).mean()
    down = (d < m) & (m < m.shift(5))
    # known at the end of that day: shift so day D's verdict applies from D+1 00:00
    down.index = down.index + pd.Timedelta(days=1)
    return down


def sim(a, h1, S, ver, dd):
    g = a == "XAU"
    cash, pos, peak, mdd = 1000.0, None, 1000.0, 0.0
    trades, si, arm, trend = [], 0, None, None
    last_protect = None
    rows = list(h1.itertuples())
    for k, r in enumerate(rows):
        ts, o, hi, lo, c = r.Index, float(r.open), float(r.high), float(r.low), float(r.close)
        while si < len(S) and S[si]["t"] <= ts:
            z = S[si]; si += 1
            trend = z["trend"]
            arm = z if (z["tests"] >= 3 and z["tfs"] >= 2 and z["atr"]) else None
        if pos is not None:
            e = pos["e"]
            pos["hi"] = max(pos["hi"], hi); pos["lo"] = min(pos["lo"], lo)
            under = c < e
            if under and pos["u_since"] is None:
                pos["u_since"] = ts
            if not under:
                if pos["u_since"] is not None:
                    pos["u_spans"].append((ts - pos["u_since"]).total_seconds() / 3600); pos["u_since"] = None
            px = why = None
            protect = False
            if ver in ("V2", "V3") and trend == "DOWN" and o >= e * 0.99 and k > pos["k"] and \
                    (ver == "V2" or bool(dd.asof(ts) if len(dd) else False)):
                px, why, protect = o, "PROTECT", True
            elif hi >= pos["tg"]:
                px, why = max(o, pos["tg"]), "TARGET"
            elif pos["hi"] >= pos["rose"] and c <= pos["back"]:
                px, why = c, "EARLY"
            if px is not None:
                if pos["u_since"] is not None:
                    pos["u_spans"].append((ts - pos["u_since"]).total_seconds() / 3600)
                cash += pos["u"] * px - PF.fee(a, px, pos["u"])
                pnl = cash - pos["start"]
                stuck = max(pos["u_spans"] or [0]) > 24
                trades.append({"why": why, "pnl": pnl, "pct": pnl / pos["start"] * 100, "stuck": stuck,
                               "stuck_h": max(pos["u_spans"] or [0]), "depth": (pos["lo"] / e - 1) * 100})
                if protect:
                    last_protect = px
                pos = None
                continue
        if pos is None and arm is not None and ts < arm["t"] + pd.Timedelta(hours=4) and o > arm["hi"] and lo <= arm["hi"]:
            e = arm["hi"]
            u = PF.buy_units(a, cash, e)
            start = cash
            cash -= u * e + PF.fee(a, e, u)
            pos = {"e": e, "u": u, "start": start, "k": k, "hi": hi, "lo": lo, "u_since": None, "u_spans": [],
                   "tg": e + 15.0 if g else e * 1.0065, "rose": e + 8.0 if g else e * 1.004,
                   "back": e + 4.0 if g else e * 1.002}
            if last_protect is not None:
                trades.append({"why": "REBUY_MARK", "cheaper": e < last_protect}); last_protect = None
            arm = None
        eq = cash + (pos["u"] * c if pos else 0.0)
        peak = max(peak, eq); mdd = min(mdd, eq / peak - 1)
    eq = cash + (pos["u"] * float(rows[-1].close) if pos else 0.0)
    open_end = None
    if pos is not None:
        span = max(pos["u_spans"] + ([(rows[-1].Index - pos["u_since"]).total_seconds() / 3600] if pos["u_since"] is not None else []) or [0])
        open_end = {"since": str(rows[pos["k"]].Index), "pct_now": round((float(rows[-1].close) / pos["e"] - 1) * 100, 2),
                    "underwater_h": round(span, 1), "depth": round((pos["lo"] / pos["e"] - 1) * 100, 2)}
    marks = [t for t in trades if t["why"] == "REBUY_MARK"]
    tr = [t for t in trades if t["why"] != "REBUY_MARK"]
    n = len(tr)
    st = [t for t in tr if t["stuck"]]
    bh = (float(rows[-1].close) / float(rows[0].open) - 1) * 100
    return {"trades": n, "per_week": round(n / max(1, (h1.index[-1] - h1.index[0]).days / 7), 2),
            "win_pct": round(sum(t["pnl"] > 0 for t in tr) / n * 100, 1) if n else None,
            "loss_pct": round(sum(t["pnl"] <= 0 for t in tr) / n * 100, 1) if n else None,
            "ever_stuck_pct": round(len(st) / n * 100, 1) if n else None,
            "stuck_mean_h": round(sum(t["stuck_h"] for t in st) / len(st), 1) if st else 0,
            "stuck_max_h": round(max((t["stuck_h"] for t in st), default=0), 1),
            "deepest_pct": round(min((t["depth"] for t in tr), default=0), 2),
            "exits": {w: sum(1 for t in tr if t["why"] == w) for w in ("TARGET", "EARLY", "PROTECT")},
            "protect_rebuy_cheaper_pct": round(sum(m["cheaper"] for m in marks) / len(marks) * 100, 1) if marks else None,
            "open_at_end": open_end, "return_pct": round((eq / 1000 - 1) * 100, 2), "max_dd_pct": round(mdd * 100, 2),
            "buy_hold_pct": round(bh, 2)}


def main():
    assets = ["XAU", "BTC", "ETH", "SOL"]
    P, S = SS.samples(assets)
    rep = {}
    for per, (lo, hi) in {"dev": (START, SPLIT), "holdout": (SPLIT, None)}.items():
        rep[per] = {}
        for ver in ("V1", "V2", "V3"):
            rep[per][ver] = {}
            for a in assets:
                h1 = P[a]["bars"]["H1"]
                dd = daily_down(h1)
                h1 = h1[(h1.index >= lo) & ((h1.index < hi) if hi is not None else True)]
                ss = [x for x in S[a] if x["t"] >= lo and (hi is None or x["t"] < hi)]
                rep[per][ver][a] = sim(a, h1, ss, ver, dd)
    (Path(__file__).parent / "report.json").write_text(json.dumps(rep, indent=1) + "\n")
    for per in rep:
        print("==", per)
        for ver in rep[per]:
            for a in assets:
                x = rep[per][ver][a]
                print(f"{ver} {a}: ret {x['return_pct']:+.1f}% (hold {x['buy_hold_pct']:+.1f}%) dd {x['max_dd_pct']}% | n {x['trades']} "
                      f"{x['per_week']}/w win {x['win_pct']}% loss {x['loss_pct']}% stuck {x['ever_stuck_pct']}% "
                      f"mean {x['stuck_mean_h']}h max {x['stuck_max_h']}h deep {x['deepest_pct']}% exits {x['exits']} "
                      f"cheaper {x['protect_rebuy_cheaper_pct']} open {x['open_at_end']}")


if __name__ == "__main__":
    main()
