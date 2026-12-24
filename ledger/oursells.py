#!/usr/bin/env python3
"""«صفقاتنا — بيع ثم إعادة شراء» our-sells-0.1 (owner 2026-12-11 «نعم» to the mockup): the holder's side of
«صفقاتنا». Every time the app told a holder «احتفظ — بِع عند X» (HOURS, VIEW, HOLD_SELL_ABOVE) and the price reached X,
a sale is recorded at X; it is bought back after the price falls T under the sale (0.65 %, gold 15 USD), trailing
0.4 % (gold 8 USD) above the lowest low since, never above the target. No stop: when the price keeps rising the trade
stays open, its result now = the sale against the last close (what the rise cost). Mirror of ourtrades.py (our-trades-0.2,
in-hour rule included). Starts at its first run (no backfill).

0.2 (owner 2026-12-16 «طبّق حتى تكون القاعدة واحدة», against exits-0.4 which kept BASE on net — the owner chose the
calmer rule): a sale not bought back at its target is bought back at max(sale × 1.03, open) the first hour whose high
is 3 % above it, or at the close after 24 open-market hours (gold: no weekend bars); one open sale per price; the
record since its start (2026-12-11) recomputed once under 0.2 (new files _02, state recalc = false).

record-1.1 (owner 2026-12-21 «الاقتراح 2», after «بعت في 3645 ثم اشتريت في 3627 ولكن لا اظن ان التطبيق سجلها»): the
VIEW SELL_REBUY idea («بِع الآن ثم أعد الشراء أدنى») is a sale too, at the price the idea gave (its sell_at), opened at
the idea's time when its first hour starts within an hour of it — the mirror of «اشترِ الآن» on the buy side
(our-trades 0.3). Same exits as rule 1.0 (−0.65 % / gold −15 USD, trail, +5 % or 48 h). One SELL_NOW per price at a
time. The whole record since 2026-12-11 is recomputed once under 1.1 (new files _04; _03 stays as it was, frozen).
"""
from __future__ import annotations

import json
from datetime import datetime, timedelta, timezone
from pathlib import Path
from typing import Optional

from ideas import BARS, FEE, FILE as IDEAS, _append, _load, _ts
import noise

VERSION = "our-sells-1.3"
# record-1.0 (owner 2026-12-20 «سجل جديد ... نثبته ونقفل عليه»): the rule, locked — tests/test_v62_record_lock.py fails on any change
# record-1.1 (owner 2026-12-21 «الاقتراح 2»): + «بِع الآن» (SELL_REBUY) recorded, record recomputed from 2026-12-11
RULE = {"record": "1.3", "locked": "2026-12-24", "noise_filter": True, "live_since": "2026-12-24", "frozen_until": "2027-02-04", "sell_now": True, "target": "−0.65 % (gold −15 USD)", "exit_pct": 5, "exit_side": "rise", "exit_hours": 48,
        "weak_now": False, "same_call_hours": 6}
# record-1.2 (owner 2026-12-23, after «بعت في 3606 واشتريت من 3588 مرتين … لم يسجل»): an old open sale no longer hides a
# new call; the same call within 6 h is one trade; a WEAK «بِع الآن» is not recorded (the app no longer says it).
# Recomputed since 2026-12-11 in new files (_05); _04 (record-1.1) stays as it was, frozen.
SAME_CALL = timedelta(hours=6)
TMAX = 48     # 0.3 (owner 2026-12-20): 48 h and 5 %, one rule for both sides
PCT = 5.0
ASSETS = ("XAU", "BTC", "ETH", "SOL", "XRP", "BNB", "DOGE")
FILE = Path("studies") / "our_sells_06.jsonl"    # FROZEN (owner 2026-12-24 «نعم»): record-1.3 does not change before 2027-02-04 — the live results start 2026-12-24.
# record-1.3 (owner 2026-12-24, noise filter); _03–_05 kept, frozen
STATE = Path("studies") / "our_sells_06_state.json"
SINCE = "2026-12-11T16:46:53Z"                   # the sell record's start (record-1.0 «since»)
OUT = Path("studies") / "our_sells_v1.json"



def _last(rows: list, k: int = 300) -> list:
    """Newest first, at most k PER ASSET (2026-12-20: one cap of 300 for all assets hid every gold win)."""
    out, seen = [], {}
    for r in reversed(rows):
        a = r.get("asset")
        if seen.get(a, 0) < k:
            seen[a] = seen.get(a, 0) + 1; out.append(r)
    return out

def target(a: str, e: float) -> float:
    return e - 15.0 if a == "XAU" else e * (1 - 0.0065)


def trail(a: str, trough: float, entry: float) -> float:
    t = trough + 8.0 if a == "XAU" else trough * 1.004
    return min(t, target(a, entry))


def _iso(t: datetime) -> str:
    return t.strftime("%Y-%m-%dT%H:%M:%SZ")


def _pct(a: str, sold: float, bought: float) -> float:
    """The holder's gain of a sale at `sold` bought back at `bought`, after fees (more units for the same money)."""
    f = FEE[a]
    return (sold * (1 - f / 2) / (bought * (1 + f / 2)) - 1) * 100


def _ideas(repo: Path) -> dict:
    out = {a: [] for a in ASSETS}
    for e in _load(repo / IDEAS):
        d = e["data"]
        if e["kind"] != "IDEA" or d.get("horizon") != "HOURS" or d.get("mode") != "holder" or d.get("asset") not in out:
            continue
        out[d["asset"]].append({"seq": e["seq"], "at": _ts(e["recorded_at"]), "exp": _ts(d["expires"]),
                                "kind": d.get("kind"), "rule": d.get("rule"), "sell_at": d.get("sell_at"),
                                "strength": d.get("strength"), "price": d.get("price"),
                                "forecast": d.get("forecast"), "level": d.get("level"), "other": d.get("other")})
    return out


def _active(ideas: list, t: datetime) -> Optional[dict]:
    cur = None
    for i in ideas:
        if i["at"] <= t:
            cur = i
    return cur if cur is not None and t < cur["exp"] else None


def _close(repo, lines, a, tr, px, bar, now):
    _append(repo / FILE, lines, "WIN", {"asset": a, "id": tr["id"], "idea": tr["idea"], "entry": tr["entry"],
                                        "opened": tr["opened"], "exit": round(px, 6), "closed": bar[0],
                                        "pnl_pct": round(_pct(a, tr["entry"], px), 4),
                                        "waited": px < target(a, tr["entry"]), "strength": tr.get("strength"),
                                        "kind": tr.get("kind", "HOLD"), "version": VERSION}, now)


def step(repo: Path, lines: list, st: dict, a: str, bar: list, ideas: list, now: datetime) -> None:
    t = _ts(bar[0]); o, h, lo, c = float(bar[1]), float(bar[2]), float(bar[3]), float(bar[4])
    # 1.1: «بِع الآن» — said before this hour began, so this whole hour already counts for its exits
    i = _active(ideas, t)
    if i and i["kind"] == "SELL_REBUY" and str(i.get("rule") or "").startswith("VIEW") and i["sell_at"] is not None \
            and i["seq"] not in st["used"] and t - i["at"] <= timedelta(hours=1) and i.get("strength") != "WEAK" \
            and noise.allows(a, bar[0], i) \
            and not any(x["asset"] == a and x.get("kind") == "SELL_NOW" and _ts(x["opened"]) >= i["at"] - SAME_CALL
                        and abs(x["entry"] - float(i["sell_at"])) < x["entry"] - target(a, x["entry"]) for x in st["open"]):
        st["seq"] += 1
        tr = {"id": st["seq"], "asset": a, "idea": i["seq"], "entry": round(float(i["sell_at"]), 6), "opened": _iso(i["at"]),
              "bar": None, "trough": None, "strength": i.get("strength"), "kind": "SELL_NOW"}
        st["used"].append(i["seq"]); st["used"] = st["used"][-500:]
        _append(repo / FILE, lines, "OPEN", {k: tr[k] for k in ("asset", "id", "idea", "entry", "opened", "strength", "kind")}
                | {"version": VERSION}, now)
        st["open"].append(tr)
    keep = []
    for tr in st["open"]:
        if tr["asset"] != a or tr["bar"] == bar[0]:
            keep.append(tr); continue
        if tr["trough"] is not None and h >= trail(a, tr["trough"], tr["entry"]):
            _close(repo, lines, a, tr, max(trail(a, tr["trough"], tr["entry"]), o), bar, now); continue
        if tr["trough"] is not None:
            tr["trough"] = min(tr["trough"], lo)
        elif lo <= target(a, tr["entry"]):
            tr["trough"] = lo
        if tr["trough"] is not None and c >= trail(a, tr["trough"], tr["entry"]):   # back up inside the hour
            _close(repo, lines, a, tr, trail(a, tr["trough"], tr["entry"]), bar, now); continue
        if tr["trough"] is None and h >= tr["entry"] * (1 + PCT / 100):            # 0.2: +3 %, bought back
            _stop(repo, lines, a, tr, max(tr["entry"] * (1 + PCT / 100), o), bar, now, "pct"); continue
        tr["n"] = tr.get("n", 0) + 1
        if tr["trough"] is None and tr["n"] >= TMAX:                              # 0.2: 24 open-market hours
            _stop(repo, lines, a, tr, c, bar, now, "time"); continue
        keep.append(tr)
    st["open"] = keep
    i = _active(ideas, t)
    if i and i["kind"] == "HOLD_SELL_ABOVE" and str(i.get("rule") or "").startswith("VIEW") and i["sell_at"] is not None \
            and i["seq"] not in st["used"] and h >= float(i["sell_at"]) \
            and not any(x["asset"] == a and _ts(x["opened"]) >= t - SAME_CALL
                        and abs(x["entry"] - max(float(i["sell_at"]), o)) < x["entry"] - target(a, x["entry"])
                        for x in st["open"]):
        e = max(float(i["sell_at"]), o)
        st["seq"] += 1
        tr = {"id": st["seq"], "asset": a, "idea": i["seq"], "entry": round(e, 6), "opened": bar[0], "bar": bar[0],
              "trough": None, "strength": i.get("strength"), "kind": "HOLD"}
        st["used"].append(i["seq"]); st["used"] = st["used"][-500:]
        _append(repo / FILE, lines, "OPEN", {k: tr[k] for k in ("asset", "id", "idea", "entry", "opened", "strength", "kind")}
                | {"version": VERSION}, now)
        st["open"].append(tr)


def _stop(repo, lines, a, tr, px, bar, now, why):
    _append(repo / FILE, lines, "STOP", {"asset": a, "id": tr["id"], "idea": tr["idea"], "entry": tr["entry"],
                                         "opened": tr["opened"], "exit": round(px, 6), "closed": bar[0], "why": why,
                                         "pnl_pct": round(_pct(a, tr["entry"], px), 4), "strength": tr.get("strength"),
                                         "kind": tr.get("kind", "HOLD"), "version": VERSION}, now)


def stats(lines: list, st: dict, last: dict, now: datetime) -> dict:
    wins = [e["data"] for e in lines if e["kind"] == "WIN"]
    stops = [e["data"] for e in lines if e["kind"] == "STOP"]
    opens = []
    for tr in st["open"]:
        c = last.get(tr["asset"])
        opens.append({"asset": tr["asset"], "id": tr["id"], "entry": tr["entry"], "opened": tr["opened"],
                      "strength": tr.get("strength"), "target": round(target(tr["asset"], tr["entry"]), 6),
                      "now": c, "now_pct": round(_pct(tr["asset"], tr["entry"], c), 4) if c else None,
                      "days": round((now - _ts(tr["opened"])).total_seconds() / 86400, 1),
                      "peak": tr.get("trough"),
                      "sell_if": round(trail(tr["asset"], tr["trough"], tr["entry"]), 6) if tr.get("trough") else None})

    def summ(ws, os_, ss=()):
        ss = list(ss)
        n = len(ws) + len(os_) + len(ss)
        real = sum(w["pnl_pct"] for w in ws) + sum(x["pnl_pct"] for x in ss)
        float_ = sum(x["now_pct"] or 0.0 for x in os_)
        return {"n": n, "wins": len(ws), "open": len(os_), "stopped": len(ss), "win_rate": round(len(ws) / n, 3) if n else None,
                "realized_pct": round(real, 3), "open_now_pct": round(float_, 3), "net_pct": round(real + float_, 3)}
    return {"version": VERSION, "rule": RULE, "since": st.get("since"), "total": summ(wins, opens, stops),
            "by_asset": {a: summ([w for w in wins if w["asset"] == a], [x for x in opens if x["asset"] == a],
                                 [x for x in stops if x["asset"] == a]) for a in ASSETS},
            "wins": _last(wins), "open": sorted(opens, key=lambda x: x["opened"]),
            "stops": _last(stops), "built_at": _iso(now)}


def apply(repo: str = ".", now: Optional[datetime] = None) -> dict:
    now = now or datetime.now(timezone.utc)
    rp = Path(repo)
    (rp / "studies").mkdir(exist_ok=True)
    lines = _load(rp / FILE)
    sp = rp / STATE
    st = json.loads(sp.read_text()) if sp.exists() else {"seq": 0, "open": [], "used": [], "last_bar": {}, "since": SINCE,
                                                         "recalc": False}   # 1.1: once, from the record's start
    ideas = _ideas(rp)
    last = {}
    for a in ASSETS:                       # 1.3: the noise filter reads the closed H1 bars up to each idea's hour
        f = rp / BARS[a]
        noise.HIST[a] = [b for b in (json.loads(f.read_text()) if f.exists() else []) if _ts(b[0]) + timedelta(hours=1) <= now]
    if st.get("recalc") is False:          # 0.2: once — the whole record again from «since»
        for a in ASSETS:
            f = rp / BARS[a]
            for b in (json.loads(f.read_text()) if f.exists() else []):
                if b[0] >= st["since"] and _ts(b[0]) + timedelta(hours=1) <= now:
                    step(rp, lines, st, a, b, ideas[a], now)
                    st["last_bar"][a] = b[0]
        st["recalc"] = True
    for a in ASSETS:
        f = rp / BARS[a]
        bars = json.loads(f.read_text()) if f.exists() else []
        bars = [b for b in bars if _ts(b[0]) + timedelta(hours=1) <= now]
        if not bars:
            continue
        last[a] = float(bars[-1][4])
        lb = st["last_bar"].get(a)
        if lb is None:
            st["last_bar"][a] = bars[-1][0]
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
        print("our sells:", r["total"])
    except Exception as e:  # noqa: BLE001
        print("our sells failed:", e)
