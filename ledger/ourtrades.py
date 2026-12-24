#!/usr/bin/env python3
"""

0.4 (owner 2026-12-14 «نعم», research/exits exits-0.1 verdict A+C, 7 of 7 assets better): every NEW trade has an exit
where the forecast failed — «اشترِ الآن» at the nearest support under it, «اشترِ عند S» at the next support under S
(none: one ATR h1 under) — sold at min(exit, open) the first hour whose low touches it; no new trade in an asset while
one of its open trades closed an hour at −0.65 % (gold −15 $) or worse; new trades only in gold and ETH (the only two
the test left positive). 0.4.1 (owner 2026-12-15, before the app was given to anyone: «كيف أسجل صفقات بقاعدة لا يعمل
بها التطبيق»): the whole record since 2026-12-09 recomputed once under 0.4 from the ideas recorded at the time — every
trade, winners as well as the stuck ones, follows the one rule; new files (_02), the state starts with recalc = false.
0.4.2 (owner 2026-12-15 «اتفقنا أن تعطي صفقات مهما كانت صفقة عالقة»): exits-0.1 variant A (it passed the bar too): the
pause is dropped; the record since 2026-12-09 is recomputed once more under A.
0.5 (owner 2026-12-15 «أعد الصفقات السابقة الرابحة والعالقة مع غلق العالقة بعد يوم أو يومين… الذهب لا يُغلق أيام العطل»;
research/exits exits-0.2 pre-registered, T24 chosen over T48 by total net): every asset again, no level exit — a trade
that has not reached its target after TMAX hours of an open market (one count per hourly bar; gold has none at the
weekend) is closed at that hour's close, whatever the price; the record since 2026-12-09 recomputed once under 0.5.
0.5.1 (owner 2026-12-16 «نعم», exits-0.3 pre-registered, P = 3 % the only one past the bar): before the 24 h, a trade is
also closed the first hour whose low is 3 % under its entry, at min(entry × 0.97, open); recomputed since 2026-12-09.
0.5.2 (owner 2026-12-20 «48 ساعة و5%»): TMAX 48 open-market hours, PCT 5 %; the record since 2026-12-09 recomputed.
0.5.3 (2026-12-20, exits-0.6): PCT 3 % with TMAX 48 — the grid rule with the least drawdown (505 vs 661 for 48h+5%); record recomputed.
0.5.4 (owner 2026-12-20 «اتفقنا على 5%»): PCT back to 5 % with TMAX 48 — the owner's rule; record recomputed (declared in studies/chain.jsonl).
«صفقاتنا» our-trades-0.1 (owner 2026-12-09 «نعم» to the mockup s2): one trade every time the app said «اشترِ عند X».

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

0.3 (owner 2026-12-13 «نعم»: «اعطاني صفقات ناجحة لكنه لم يسجلها»): the VIEW BUY_NOW idea («اشترِ الآن») is a trade
too — bought at the idea's own price (buy_at, the price when the app said it), from the next closed hour on the same
exits (target 0.65 % / 15 USD, trail, no stop). One BUY_NOW trade per asset at a time (the idea is re-recorded every
hour while it stands — 0.3.1: one per price, a new «اشترِ الآن» 0.65 % away from every open one is its own
trade; 0.3 held them all behind one old open trade, so it was reset and rebuilt, a RESET line says so), and only in the hour right after it was said (its price is that moment's). Backfilled once from «since» on the recorded ideas (each one recorded before the bars it uses).
"""
from __future__ import annotations

import json

try:
    from . import noise
except ImportError:
    import noise
from datetime import datetime, timedelta, timezone
from pathlib import Path
from typing import Optional

from ideas import BARS, FEE, FILE as IDEAS, _append, _load, _ts
import noise

VERSION = "our-trades-1.3"
# record-1.0 (owner 2026-12-20 «سجل جديد ... نثبته ونقفل عليه»): the rule, locked — tests/test_v62_record_lock.py fails on any change
RULE = {"record": "1.3", "locked": "2026-12-24", "noise_filter": True, "live_since": "2026-12-24", "frozen_until": "2027-02-04", "target": "+0.65 % (gold +15 USD)", "exit_pct": 5, "exit_hours": 48,
        "weak_now": False, "same_call_hours": 6}
# record-1.2 (owner 2026-12-23 «نعم ... اريده ان يعطي توصيات جيدة وليس كل لحظات توصية تتغير يسجلها»):
#  · a WEAK «اشترِ الآن» is not recorded (the app no longer says it either);
#  · the same call repeated (an open BUY_NOW within the target distance, opened in the last 6 h) is one trade;
#  · an older open trade no longer hides a new strong call (1.0 held every new call behind it).
# Targets unchanged (owner: «10 دولار فما فوق … وانت قرر» — +15 USD / +0.65 % kept: net of the 0.15 % round-trip fee).
# The whole record since 2026-12-09 is recomputed under 1.2 in new files (_04); _03 stays as it was, frozen.
# FROZEN (owner 2026-12-24 «نعم»): record-1.3 does not change before 2027-02-04 — the live results start 2026-12-24.
# record-1.3 (owner 2026-12-24 «2»): a «اشترِ الآن» is recorded only when the app shows it — the noise filter
# (ledger/noise.py, the same numbers as the app). Recomputed again since 2026-12-09 in _05; _04 (1.2) stays, frozen.
SINCE = "2026-12-09T21:08:56Z"
SAME_CALL = timedelta(hours=6)
ASSETS = ("XAU", "BTC", "ETH", "SOL", "XRP", "BNB", "DOGE")
FILE = Path("studies") / "our_trades_05.jsonl"    # record-1.3 (owner 2026-12-24); _03, _04 are kept, frozen
STATE = Path("studies") / "our_trades_05_state.json"
OUT = Path("studies") / "our_trades_v2.json"



def _last(rows: list, k: int = 300) -> list:
    """Newest first, at most k PER ASSET (2026-12-20: one cap of 300 for all assets hid every gold win)."""
    out, seen = [], {}
    for r in reversed(rows):
        a = r.get("asset")
        if seen.get(a, 0) < k:
            seen[a] = seen.get(a, 0) + 1; out.append(r)
    return out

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
                                "strength": d.get("strength"), "price": d.get("price"),
                                "supports": d.get("supports") or [], "atr": d.get("atr_h1"),
                                "forecast": d.get("forecast"), "level": d.get("level"), "other": d.get("other")})
    return out


def _active(ideas: list, t: datetime) -> Optional[dict]:
    cur = None
    for i in ideas:            # in record order: the last one recorded before t is the one the app showed
        if i["at"] <= t:
            cur = i
    return cur if cur is not None and t < cur["exp"] else None


LIVE = ("XAU", "BTC", "ETH", "SOL", "XRP", "BNB", "DOGE")   # 0.5: every asset again (owner)
TMAX = 48                  # 0.5.2 (owner 2026-12-20): 48 (was 24); 0.5: open-market hours before a trade that has not reached its target is closed
PCT = 5.0                  # 0.5.4 (owner 2026-12-20 «اتفقنا على 5%»): back to 5 % (0.5.3 was 3)


def _exit(i: dict, e: float) -> Optional[float]:
    sup = sorted([float(x) for x in i.get("supports") or [] if x is not None and float(x) < e - 1e-12], reverse=True)
    if i["kind"] == "BUY_NOW":
        return sup[0] if sup else None
    lower = [x for x in sup if x < float(i["buy_at"]) * (1 - 1e-6)]
    return lower[0] if lower else (float(i["buy_at"]) - float(i["atr"]) if i.get("atr") else None)


def _hurt(a: str, tr: dict, c: float) -> bool:
    return c <= tr["entry"] - 15.0 if a == "XAU" else c <= tr["entry"] * (1 - 0.0065)


def step(repo: Path, lines: list, st: dict, a: str, bar: list, ideas: list, now: datetime,
         kinds: tuple = ("WAIT_DIP", "BUY_NOW"), v04: bool = True) -> None:
    t = _ts(bar[0]); o, h, lo, c = float(bar[1]), float(bar[2]), float(bar[3]), float(bar[4])
    blocked = v04 and a not in LIVE      # 0.4.2 (owner 2026-12-15): no pause while one is losing — capital is split
    # 0.3: «اشترِ الآن» — the idea was said before this hour began, so this whole hour already counts for its exits
    i = _active(ideas, t)
    if i and not blocked and i["kind"] == "BUY_NOW" and "BUY_NOW" in kinds and str(i.get("rule") or "").startswith("VIEW") \
            and i["buy_at"] is not None and i["seq"] not in st["used"] and t - i["at"] <= timedelta(hours=1) \
            and i.get("strength") != "WEAK" and noise.allows(a, bar[0], i) \
            and not any(x["asset"] == a and x.get("kind") == "BUY_NOW" and _ts(x["opened"]) >= i["at"] - SAME_CALL
                        and abs(x["entry"] - float(i["buy_at"])) < target(a, x["entry"]) - x["entry"] for x in st["open"]):
        st["seq"] += 1
        tr = {"id": st["seq"], "asset": a, "idea": i["seq"], "entry": round(float(i["buy_at"]), 6), "opened": _iso(i["at"]),
              "bar": None, "peak": None, "strength": i.get("strength"), "kind": "BUY_NOW"}
        if v04:
            tr["stop"] = None; tr["n"] = 0     # 0.5: the clock, not a level
        st["used"].append(i["seq"]); st["used"] = st["used"][-500:]
        _append(repo / FILE, lines, "OPEN", {k: tr[k] for k in ("asset", "id", "idea", "entry", "opened", "strength", "kind")}
                | {"version": VERSION}, now)
        st["open"].append(tr)
    keep = []
    for tr in st["open"]:
        if tr["asset"] != a or tr["bar"] == bar[0] or tr.get("kind", "WAIT_DIP") not in kinds:
            keep.append(tr); continue
        if tr["peak"] is not None and lo <= trail(a, tr["peak"], tr["entry"]):
            px = min(trail(a, tr["peak"], tr["entry"]), o)
            _append(repo / FILE, lines, "WIN", {"asset": a, "id": tr["id"], "idea": tr["idea"], "entry": tr["entry"],
                                                "opened": tr["opened"], "exit": round(px, 6), "closed": bar[0],
                                                "pnl_pct": round(_pct(a, tr["entry"], px), 4),
                                                "waited": px > target(a, tr["entry"]), "strength": tr.get("strength"),
                                                "kind": tr.get("kind", "WAIT_DIP"), "version": VERSION}, now)
            continue
        if tr["peak"] is None and tr.get("stop") is not None and lo <= tr["stop"]:   # 0.4: the forecast failed
            px = min(tr["stop"], o)
            _append(repo / FILE, lines, "STOP", {"asset": a, "id": tr["id"], "idea": tr["idea"], "entry": tr["entry"],
                                                 "opened": tr["opened"], "exit": round(px, 6), "closed": bar[0],
                                                 "pnl_pct": round(_pct(a, tr["entry"], px), 4), "strength": tr.get("strength"),
                                                 "kind": tr.get("kind", "WAIT_DIP"), "version": VERSION}, now)
            continue
        if tr["peak"] is not None:
            tr["peak"] = max(tr["peak"], h)
        elif h >= target(a, tr["entry"]):
            tr["peak"] = h
        # 0.2 (owner screenshot 2026-12-10: SOL «رابحة −0.57%»): the hour rose to its high and CLOSED under the sell
        # level — the price crossed that level inside the hour, so the sale is there, never at the next open under it
        if tr["peak"] is not None and c <= trail(a, tr["peak"], tr["entry"]):
            px = trail(a, tr["peak"], tr["entry"])
            _append(repo / FILE, lines, "WIN", {"asset": a, "id": tr["id"], "idea": tr["idea"], "entry": tr["entry"],
                                                "opened": tr["opened"], "exit": round(px, 6), "closed": bar[0],
                                                "pnl_pct": round(_pct(a, tr["entry"], px), 4),
                                                "waited": px > target(a, tr["entry"]), "strength": tr.get("strength"),
                                                "kind": tr.get("kind", "WAIT_DIP"), "version": VERSION}, now)
            continue
        if "n" in tr and tr["peak"] is None and lo <= tr["entry"] * (1 - PCT / 100):   # 0.5.1: −3 %
            px = min(tr["entry"] * (1 - PCT / 100), o)
            _append(repo / FILE, lines, "STOP", {"asset": a, "id": tr["id"], "idea": tr["idea"], "entry": tr["entry"],
                                                 "opened": tr["opened"], "exit": round(px, 6), "closed": bar[0], "why": "pct",
                                                 "pnl_pct": round(_pct(a, tr["entry"], px), 4), "strength": tr.get("strength"),
                                                 "kind": tr.get("kind", "WAIT_DIP"), "version": VERSION}, now)
            continue
        if "n" in tr:                            # 0.5: one open-market hour more
            tr["n"] += 1
            if tr["peak"] is None and tr["n"] >= TMAX:
                _append(repo / FILE, lines, "STOP", {"asset": a, "id": tr["id"], "idea": tr["idea"], "entry": tr["entry"],
                                                     "opened": tr["opened"], "exit": round(c, 6), "closed": bar[0], "why": "time",
                                                     "pnl_pct": round(_pct(a, tr["entry"], c), 4), "strength": tr.get("strength"),
                                                     "kind": tr.get("kind", "WAIT_DIP"), "version": VERSION}, now)
                continue
        tr["hurt"] = _hurt(a, tr, c)
        keep.append(tr)
    st["open"] = keep
    blocked = v04 and a not in LIVE      # 0.4.2 (owner 2026-12-15): no pause while one is losing — capital is split
    if i and not blocked and i["kind"] == "WAIT_DIP" and "WAIT_DIP" in kinds and str(i.get("rule") or "").startswith("VIEW") and i["buy_at"] is not None \
            and i["seq"] not in st["used"] and lo <= float(i["buy_at"]):
        e = min(float(i["buy_at"]), o)
        st["seq"] += 1
        tr = {"id": st["seq"], "asset": a, "idea": i["seq"], "entry": round(e, 6), "opened": bar[0], "bar": bar[0],
              "peak": None, "strength": i.get("strength"), "kind": "WAIT_DIP"}
        if v04:
            tr["stop"] = None; tr["n"] = 0
        st["used"].append(i["seq"]); st["used"] = st["used"][-500:]
        _append(repo / FILE, lines, "OPEN", {k: tr[k] for k in ("asset", "id", "idea", "entry", "opened", "strength")}
                | {"version": VERSION}, now)
        st["open"].append(tr)


def correct(repo: Path, lines: list, st: dict, bars: dict, now: datetime) -> int:
    """0.2, once per trade: a 0.1 win sold under its target (the hour fell back under the sell level and the next
    hour opened lower) is replayed on the same bars with the 0.2 rule. The record is append-only: a CORRECT line says
    what the 0.1 line should have said; a trade the replay still holds goes back to the open trades."""
    done = {e["data"]["id"] for e in lines if e["kind"] == "CORRECT"}
    n = 0
    for e in [x for x in lines if x["kind"] == "WIN"]:
        d = e["data"]
        a = d["asset"]
        if d.get("version") != "our-trades-0.1" or d["id"] in done or d["exit"] >= target(a, d["entry"]) - 1e-9:
            continue
        bs = [b for b in bars.get(a) or [] if b[0] > d["opened"]]
        if not bs:
            continue
        peak, out = None, None
        for b in bs:
            o, h, lo, c = (float(v) for v in b[1:5])
            if peak is not None and lo <= trail(a, peak, d["entry"]):
                out = (min(trail(a, peak, d["entry"]), o), b[0]); break
            peak = max(peak, h) if peak is not None else (h if h >= target(a, d["entry"]) else None)
            if peak is not None and c <= trail(a, peak, d["entry"]):
                out = (trail(a, peak, d["entry"]), b[0]); break
        fix = {"id": d["id"], "asset": a, "was_exit": d["exit"], "reason": "0.2: fell back under the sell level inside the hour",
               "version": VERSION}
        if out:
            fix |= {"exit": round(out[0], 6), "closed": out[1], "pnl_pct": round(_pct(a, d["entry"], out[0]), 4),
                    "waited": out[0] > target(a, d["entry"])}
        else:
            fix |= {"reopen": True}
            st["open"].append({"id": d["id"], "asset": a, "idea": d["idea"], "entry": d["entry"], "opened": d["opened"],
                               "bar": bs[-1][0], "peak": peak, "strength": d.get("strength")})
        _append(repo / FILE, lines, "CORRECT", fix, now)
        n += 1
    return n


def stats(lines: list, st: dict, last: dict, now: datetime) -> dict:
    fixes = {e["data"]["id"]: e["data"] for e in lines if e["kind"] == "CORRECT"}
    resets = [k for k, e in enumerate(lines) if e["kind"] == "RESET"]
    cut = resets[-1] if resets else -1
    wins = []
    for k, e in enumerate(lines):
        if e["kind"] != "WIN":
            continue
        if k < cut and e["data"].get("kind") == "BUY_NOW":
            continue
        d, f = e["data"], fixes.get(e["data"]["id"])
        if f and f.get("reopen") and d.get("version") == "our-trades-0.1":
            continue
        if f and d.get("version") == "our-trades-0.1":
            d = dict(d, exit=f["exit"], closed=f["closed"], pnl_pct=f["pnl_pct"], waited=f["waited"], corrected=True)
        wins.append(dict(d, kind=d.get("kind", "WAIT_DIP")))
    opens = []
    for tr in st["open"]:
        c = last.get(tr["asset"])
        opens.append({"asset": tr["asset"], "id": tr["id"], "kind": tr.get("kind", "WAIT_DIP"), "entry": tr["entry"], "opened": tr["opened"],
                      "strength": tr.get("strength"), "target": round(target(tr["asset"], tr["entry"]), 6),
                      "now": c, "now_pct": round(_pct(tr["asset"], tr["entry"], c), 4) if c else None,
                      "days": round((now - _ts(tr["opened"])).total_seconds() / 86400, 1),
                      # target reached: it now waits while the price rises and sells at this level (2026-12-10)
                      "peak": tr.get("peak"), "sell_if": round(trail(tr["asset"], tr["peak"], tr["entry"]), 6) if tr.get("peak") else None,
                      "stop": tr.get("stop")})
    stops = [dict(e["data"]) for e in lines if e["kind"] == "STOP"]    # 0.4: closed at the exit, a loss

    def summ(ws, os_, ss=()):
        ss = list(ss)
        n = len(ws) + len(os_) + len(ss)
        real = sum(w["pnl_pct"] for w in ws) + sum(x["pnl_pct"] for x in ss)
        float_ = sum(x["now_pct"] or 0.0 for x in os_)
        return {"n": n, "wins": len(ws), "open": len(os_), "stopped": len(ss), "win_rate": round(len(ws) / n, 3) if n else None,
                "realized_pct": round(real, 3), "open_now_pct": round(float_, 3), "net_pct": round(real + float_, 3)}
    return {"version": VERSION, "rule": RULE, "since": st.get("since"), "total": summ(wins, opens, stops), "live": list(LIVE),
            "by_asset": {a: summ([w for w in wins if w["asset"] == a], [x for x in opens if x["asset"] == a],
                                 [x for x in stops if x["asset"] == a]) for a in ASSETS},
            "wins": _last(wins), "open": sorted(opens, key=lambda x: x["opened"]),
            "stops": _last(stops),
            "built_at": _iso(now)}


def apply(repo: str = ".", now: Optional[datetime] = None) -> dict:
    now = now or datetime.now(timezone.utc)
    rp = Path(repo)
    (rp / "studies").mkdir(exist_ok=True)
    lines = _load(rp / FILE)
    sp = rp / STATE
    st = json.loads(sp.read_text()) if sp.exists() else {"seq": 0, "open": [], "used": [], "last_bar": {}, "since": SINCE,
                                                         "recalc": False, "buy_now_from": SINCE, "buy_now_v": "0.3.1"}
    ideas = _ideas(rp)
    last, allb = {}, {}
    for a in ASSETS:
        f = rp / BARS[a]
        bars = json.loads(f.read_text()) if f.exists() else []
        bars = [b for b in bars if _ts(b[0]) + timedelta(hours=1) <= now]
        allb[a] = bars
    noise.HIST.update(allb)
    correct(rp, lines, st, allb, now)
    if st.get("recalc") is False:          # 0.4.1: once — the whole record again from «since» under 0.4, then on as usual
        for a in ASSETS:
            for b in allb[a]:
                if b[0] >= st["since"]:
                    step(rp, lines, st, a, b, ideas[a], now)
                    st["last_bar"][a] = b[0]
        st["recalc"] = True
    if st.get("buy_now_from") and st.get("buy_now_v") != "0.3.1":   # 0.3.1: rebuild «اشترِ الآن» once, per price
        drop = [x for x in st["open"] if x.get("kind") == "BUY_NOW"]
        ids = {e["data"]["idea"] for e in lines if e["kind"] == "OPEN" and e["data"].get("kind") == "BUY_NOW"}
        _append(rp / FILE, lines, "RESET", {"kind": "BUY_NOW", "dropped_open": len(drop), "version": VERSION,
                "reason": "0.3 held every new «اشترِ الآن» behind one old open trade of the asset; rebuilt one per price"}, now)
        st["open"] = [x for x in st["open"] if x.get("kind") != "BUY_NOW"]
        st["used"] = [u for u in st["used"] if u not in ids]
        st["buy_now_from"] = None
    if not st.get("buy_now_from"):         # 0.3: once — «اشترِ الآن» since the start, on the bars already walked
        since = st.get("since") or _iso(now)
        for a in ASSETS:
            lb = st["last_bar"].get(a)
            for b in allb[a]:
                if lb is not None and since <= b[0] <= lb:
                    step(rp, lines, st, a, b, ideas[a], now, ("BUY_NOW",), v04=False)
        st["buy_now_from"] = since
        st["buy_now_v"] = "0.3.1"
    for a in ASSETS:
        bars = allb[a]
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
