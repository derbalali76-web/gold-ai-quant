#!/usr/bin/env python3
"""«صفقاتنا» — 2026-12-08 (owner «نعم»): built from the SAME trades as «ماذا لو اتبعت التطبيق», the virtual account
paper-portfolio-0.2 (studies/portfolio_02.jsonl), so the two pages can never disagree. The file format is unchanged.
The idea-by-idea replay below (`trade`) is kept for the history and its tests; `build` no longer uses it.

(before 2026-12-08:) «صفقاتنا» (owner 2026-12-04: «اريدها ان تحسب كل مرة قلت اشتر ثم بع او بع ثم اشتر وكل صفقة تسجل معها مدة تنفيذها»).

A DISPLAY derived from studies/beginner_ideas.jsonl (it scores nothing new and changes no ledger line): every
hours-horizon idea the app showed as a trade becomes one row, replayed on the same closed H1 bars and with the same
rules as ideas.score():
  BUY_NOW     «اشترِ ثم بِع»   bought at the idea's price at the idea time; sold at the target or the cancel level
                                (a bar touching both counts as the cancel), else at the last close of its 24 h window;
  WAIT_DIP    «اشترِ عند الدعم» only if the price reached the buy level (bought there, at that bar), then as above;
  SELL_REBUY  «بِع ثم اشترِ»   sold at the idea's price; bought back at the buy-back level if reached, else at the last
                                close of the window. Result = the extra units gained (+) or lost (−), in %.
Fees: crypto 0.15 % round trip, gold 2 USD per ounce round trip (ideas.FEE). Duration = from the entry to the exit bar's
end. Output: studies/our_trades.json (last 300 rows + a summary per asset and in total).
"""
from __future__ import annotations

import json
from datetime import datetime, timedelta, timezone
from pathlib import Path
from typing import Optional

from ideas import BARS, FEE, FILE, _load, _ts

OUT = Path("studies") / "our_trades.json"
KINDS = ("BUY_NOW", "WAIT_DIP", "SELL_REBUY")


def _iso(t: datetime) -> str:
    return t.strftime("%Y-%m-%dT%H:%M:%SZ")


def _long(bars, i0, entry, target, stop, f):
    for b in bars[i0:]:
        if stop is not None and b[3] <= stop:
            px = min(stop, b[1]); return px, b, "STOP", px * (1 - f) / (entry * (1 + f)) - 1
        if target is not None and b[2] >= target:
            px = max(target, b[1]); return px, b, "TARGET", px * (1 - f) / (entry * (1 + f)) - 1
    b = bars[-1]
    return b[4], b, "END", b[4] * (1 - f) / (entry * (1 + f)) - 1


def trade(idea: dict, rec: datetime, bars: list) -> Optional[dict]:
    k, a, f = idea["kind"], idea["asset"], FEE[idea["asset"]]
    if not bars or k not in KINDS:
        return None
    if k == "BUY_NOW":
        entry, t_in, i0 = idea["price"], rec, 0
        px, b, how, r = _long(bars, 0, entry, idea.get("sell_at"), idea.get("invalid"), f)
    elif k == "WAIT_DIP":
        S = idea.get("buy_at")
        j = next((i for i, b in enumerate(bars) if S is not None and b[3] <= S), None)
        if j is None:
            return None                      # never bought: not a trade
        entry, t_in = min(S, bars[j][1]), _ts(bars[j][0])
        rest = bars[j + 1:] or [bars[j]]
        px, b, how, r = _long(rest, 0, entry, idea.get("sell_at"), idea.get("invalid"), f)
    else:  # SELL_REBUY
        entry, t_in, S = idea["price"], rec, idea.get("buy_at")
        j = next((i for i, b in enumerate(bars) if S is not None and b[3] <= S), None)
        b = bars[-1] if j is None else bars[j]
        px = b[4] if j is None else min(S, b[1])
        how = "END" if j is None else "TARGET"
        r = entry * (1 - f) / (px * (1 + f)) - 1
    t_out = _ts(b[0]) + timedelta(hours=1)
    return {"asset": a, "kind": k, "side": "SELL_FIRST" if k == "SELL_REBUY" else "BUY_FIRST",
            "entry": round(entry, 6), "entry_at": _iso(t_in), "exit": round(px, 6), "exit_at": _iso(t_out),
            "exit_why": how, "result_pct": round(100 * r, 4),
            "minutes": max(0, int((t_out - t_in).total_seconds() // 60)), "version": idea.get("version")}


PORTFOLIO = Path("studies") / "portfolio_03.jsonl"   # 0.3: the trend method


def build(repo: str = ".", now: Optional[datetime] = None) -> dict:
    rp = Path(repo)
    lines = _load(rp / PORTFOLIO)
    sells: dict = {}
    for e in lines:
        if e["kind"] == "SELL":
            sells[(e["data"]["asset"], e["data"]["idea"])] = e["data"]["price"]
    rows = []
    for e in lines:
        if e["kind"] != "CLOSED":
            continue
        d = e["data"]
        t_in, t_out = _ts(d["opened"]), _ts(d["closed"]) + timedelta(hours=1)
        rows.append({"asset": d["asset"], "kind": "ACCOUNT", "side": "BUY_FIRST", "entry": d["entry"],
                     "entry_at": _iso(t_in), "exit": sells.get((d["asset"], d["idea"])), "exit_at": _iso(t_out),
                     "exit_why": d["why"], "result_pct": round(d["pnl_pct"], 4),
                     "minutes": max(0, int((t_out - t_in).total_seconds() // 60)), "version": d.get("version"),
                     "seq": d["idea"], "mode": "cash"})
    rows.sort(key=lambda x: x["entry_at"])

    def summ(rs):
        n = len(rs)
        if not n:
            return {"n": 0}
        w = sum(1 for r in rs if r["result_pct"] > 0)
        return {"n": n, "wins": w, "win_rate": round(w / n, 3), "sum_pct": round(sum(r["result_pct"] for r in rs), 3),
                "avg_pct": round(sum(r["result_pct"] for r in rs) / n, 3),
                "avg_minutes": int(sum(r["minutes"] for r in rs) / n),
                "targets": sum(1 for r in rs if r["exit_why"] == "TARGET"),
                "stops": sum(1 for r in rs if r["exit_why"] == "STOP")}

    out = {"since": rows[0]["entry_at"] if rows else None, "total": summ(rows),
           "by_asset": {a: summ([r for r in rows if r["asset"] == a]) for a in sorted({r["asset"] for r in rows})},
           "by_side": {s: summ([r for r in rows if r["side"] == s]) for s in ("BUY_FIRST", "SELL_FIRST")},
           "trades": list(reversed(rows[-300:])),
           "built_at": _iso(now or datetime.now(timezone.utc))}
    (rp / OUT).write_text(json.dumps(out, indent=1, ensure_ascii=False) + "\n")
    return out


if __name__ == "__main__":
    import sys
    try:
        r = build(sys.argv[1] if len(sys.argv) > 1 else ".")
        print("trades:", r["total"])
    except Exception as e:  # noqa: BLE001  (never blocks the ledger)
        print("trades failed:", e)
