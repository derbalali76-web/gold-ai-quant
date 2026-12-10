#!/usr/bin/env python3
"""«صفقاتنا» our-trades-0.1 (owner 2026-12-09 «نعم» to the mockup s2): one trade every time the app said «اشترِ عند X».

Owner: «اريده ان يسجل عندما يقول التطبيق اشتر من السعر كذا اذا ارتد بنسبة 0.65 يبيع ويسجل صفقة ناجحة واذا رأى التطبيق
ان السعر ما زال صاعدا ينتظر ثم يبيع وكل صفقة يسجلها بنسبة ربح. صفقات مفتوحة اذا لم يرتد السعر وكسر السعر ... تبقى
صفقة مفتوحة ويسجلها التطبيق. صفقاتنا تكون ذات فصلين فصل لصفقات رابحة واخرى معلقة ونسبة النجاح». And (agreed): every
open trade shows its loss now and how long it has been open, with the net of all trades.

Rules (research/support_strength, written before its run):
  OPEN  — at a closed H1 bar, the active HOURS «أملك سيولة» idea of the asset is a VIEW WAIT_DIP («⏳ انتظر — اشترِ عند X»)
          and the bar's low reaches X: bought at X (or the open if lower). One trade per idea.
  WIN   — after the price is T above the entry (0.65 %, gold 15 USD) it trails: sold when a later bar falls 0.4 % (gold
          8 USD) under the highest high since, never under the target itself (from 2026-12-10) — «انتظر لأن الصعود استمر» when that is above entry + T. Fees as ideas.FEE.
  OPEN stays open, without a stop, until it wins. Its loss now = the last close against the entry.
Files: studies/our_trades_01.jsonl (append-only, hash-chained OPEN / WIN lines), studies/our_trades_01_state.json,
studies/our_trades_v2.json (what the app reads). Starts at its first run (no backfill).
"""
from __future__ import annotations

import json
from datetime import datetime, timedelta, timezone
from pathlib import Path
from typing import Optional

from ideas import BARS, FEE, FILE as IDEAS, _append, _load, _ts

VERSION = "our-trades-0.1"
ASSETS = ("XAU", "BTC", "ETH", "SOL", "XRP", "BNB", "DOGE")
FILE = Path("studies") / "our_trades_01.jsonl"
STATE = Path("studies") / "our_trades_01_state.json"
OUT = Path("studies") / "our_trades_v2.json"


def target(a: str, e: float) -> float:
    return e + 15.0 if a == "XAU" else e * 1.0065


def trail(a: str, peak: float, entry: Optional[float] = None) -> float:
    """The sell level once the target is reached: 0.4 % (gold 8 USD) under the highest high — and, from 2026-12-10
    (owner «نعم» to protecting the target), never under the target itself."""
    t = peak - 8.0 if a == "XAU" else peak * 0.996
    return max(t, target(a, entry)) if entry is not None else t


def _iso(t: datetime) -> str:
    return t.strftime("%Y-%m-%dT%H:%M:%SZ")


def _pct(a: str, buy: float, sell: float) -> float:
    f = FEE[a]
    return (sell * (1 - f / 2) / (buy * (1 + f / 2)) - 1) * 100


def _ideas(repo: Path) -> dict:
    out = {a: [] for a in ASSETS}
    for e in _load(repo / IDEAS):
        d = e["data"]
        if e["kind"] != "IDEA" or d.get("horizon") != "HOURS" or d.get("mode") != "cash" or d.get("asset") not in out:
            continue
        out[d["asset"]].append({"seq": e["seq"], "at": _ts(e["recorded_at"]), "exp": _ts(d["expires"]),
                                "kind": d.get("kind"), "rule": d.get("rule"), "buy_at": d.get("buy_at"),
                                "strength": d.get("strength")})
    return out


def _active(ideas: list, t: datetime) -> Optional[dict]:
    cur = None
    for i in ideas:            # in record order: the last one recorded before t is the one the app showed
        if i["at"] <= t:
            cur = i
    return cur if cur is not None and t < cur["exp"] else None


def step(repo: Path, lines: list, st: dict, a: str, bar: list, ideas: list, now: datetime) -> None:
    t = _ts(bar[0]); o, h, lo = float(bar[1]), float(bar[2]), float(bar[3])
    keep = []
    for tr in st["open"]:
        if tr["asset"] != a or tr["bar"] == bar[0]:
            keep.append(tr); continue
        if tr["peak"] is not None and lo <= trail(a, tr["peak"], tr["entry"]):
            px = min(trail(a, tr["peak"], tr["entry"]), o)
            _append(repo / FILE, lines, "WIN", {"asset": a, "id": tr["id"], "idea": tr["idea"], "entry": tr["entry"],
                                                "opened": tr["opened"], "exit": round(px, 6), "closed": bar[0],
                                                "pnl_pct": round(_pct(a, tr["entry"], px), 4),
                                                "waited": px > target(a, tr["entry"]), "strength": tr.get("strength"),
                                                "version": VERSION}, now)
            continue
        if tr["peak"] is not None:
            tr["peak"] = max(tr["peak"], h)
        elif h >= target(a, tr["entry"]):
            tr["peak"] = h
        keep.append(tr)
    st["open"] = keep
    i = _active(ideas, t)
    if i and i["kind"] == "WAIT_DIP" and str(i.get("rule") or "").startswith("VIEW") and i["buy_at"] is not None \
            and i["seq"] not in st["used"] and lo <= float(i["buy_at"]):
        e = min(float(i["buy_at"]), o)
        st["seq"] += 1
        tr = {"id": st["seq"], "asset": a, "idea": i["seq"], "entry": round(e, 6), "opened": bar[0], "bar": bar[0],
              "peak": None, "strength": i.get("strength")}
        st["used"].append(i["seq"]); st["used"] = st["used"][-500:]
        _append(repo / FILE, lines, "OPEN", {k: tr[k] for k in ("asset", "id", "idea", "entry", "opened", "strength")}
                | {"version": VERSION}, now)
        st["open"].append(tr)


def stats(lines: list, st: dict, last: dict, now: datetime) -> dict:
    wins = [e["data"] for e in lines if e["kind"] == "WIN"]
    opens = []
    for tr in st["open"]:
        c = last.get(tr["asset"])
        opens.append({"asset": tr["asset"], "id": tr["id"], "entry": tr["entry"], "opened": tr["opened"],
                      "strength": tr.get("strength"), "target": round(target(tr["asset"], tr["entry"]), 6),
                      "now": c, "now_pct": round(_pct(tr["asset"], tr["entry"], c), 4) if c else None,
                      "days": round((now - _ts(tr["opened"])).total_seconds() / 86400, 1),
                      # target reached: it now waits while the price rises and sells at this level (2026-12-10)
                      "peak": tr.get("peak"), "sell_if": round(trail(tr["asset"], tr["peak"], tr["entry"]), 6) if tr.get("peak") else None})

    def summ(ws, os_):
        n = len(ws) + len(os_)
        real = sum(w["pnl_pct"] for w in ws)
        float_ = sum(x["now_pct"] or 0.0 for x in os_)
        return {"n": n, "wins": len(ws), "open": len(os_), "win_rate": round(len(ws) / n, 3) if n else None,
                "realized_pct": round(real, 3), "open_now_pct": round(float_, 3), "net_pct": round(real + float_, 3)}
    return {"version": VERSION, "since": st.get("since"), "total": summ(wins, opens),
            "by_asset": {a: summ([w for w in wins if w["asset"] == a], [x for x in opens if x["asset"] == a]) for a in ASSETS},
            "wins": list(reversed(wins[-300:])), "open": sorted(opens, key=lambda x: x["opened"]),
            "built_at": _iso(now)}


def apply(repo: str = ".", now: Optional[datetime] = None) -> dict:
    now = now or datetime.now(timezone.utc)
    rp = Path(repo)
    (rp / "studies").mkdir(exist_ok=True)
    lines = _load(rp / FILE)
    sp = rp / STATE
    st = json.loads(sp.read_text()) if sp.exists() else {"seq": 0, "open": [], "used": [], "last_bar": {}, "since": _iso(now)}
    ideas = _ideas(rp)
    last = {}
    for a in ASSETS:
        f = rp / BARS[a]
        bars = json.loads(f.read_text()) if f.exists() else []
        bars = [b for b in bars if _ts(b[0]) + timedelta(hours=1) <= now]
        if not bars:
            continue
        last[a] = float(bars[-1][4])
        lb = st["last_bar"].get(a)
        if lb is None:
            st["last_bar"][a] = bars[-1][0]      # start from now: no backfill
            continue
        for b in bars:
            if b[0] > lb:
                step(rp, lines, st, a, b, ideas[a], now)
                st["last_bar"][a] = b[0]
    sp.write_text(json.dumps(st, sort_keys=True) + "\n")
    out = stats(lines, st, last, now)
    (rp / OUT).write_text(json.dumps(out, indent=1, ensure_ascii=False) + "\n")
    return out


if __name__ == "__main__":
    import sys
    try:
        r = apply(sys.argv[1] if len(sys.argv) > 1 else ".")
        print("our trades:", r["total"])
    except Exception as e:  # noqa: BLE001  (never blocks the ledger)
        print("our trades failed:", e)
