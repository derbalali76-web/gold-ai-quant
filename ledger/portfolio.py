#!/usr/bin/env python3
"""paper-portfolio-0.2 (2026-12-08) — ONE set of rules for «صفقاتنا» and «ماذا لو اتبعت التطبيق» (owner: «نعم»).
Changes from 0.1 (whose lines stay frozen in studies/portfolio.jsonl, final stats in studies/portfolio_01_stats.json):
  * sell EVERYTHING at the target (no half + trailing) — the way the owner trades (+0.65 % crypto, +15 USD gold);
  * stop = the idea's cancel level, but never further than −1.5 % (crypto) / −25 USD (gold) from the entry;
  * no time limit (owner, 2026-12-08 12:10, before 0.2 made any trade): a trade ends only at the target or the stop;
  * rule 2 (owner, 2026-12-08 18:36): a trade is also sold (FLIP) at the open of the first bar after a holder plan
    «بِع ثم اشترِ» (SELL_REBUY) is recorded for the asset after the entry — the analysis says the price turns down;
  * all seven assets start together with the first 0.2 run; no backfill. Lines: studies/portfolio_02.jsonl.

(0.1 text, kept for the history:) paper-portfolio-0.1 — a virtual 1000 USD per asset that trades the app's own hours-horizon ideas, in public.

PRE-REGISTERED 2026-12-02 (owner: «نفرض له 1000 دولار ويتداول بنفسه … ويسجل راس المال والارباح وكأنه تداول افتراضي»;
rules approved: half at the target + half with a 1 % trailing stop; sell at a loss when the idea's cancel level breaks,
then buy again at the next support). It starts with the first run; there is no backfill. A new version gets a new name.

WHAT IT TRADES. Only the HOURS-horizon, cash ideas of beginner-ideas (>= 0.5) written to studies/beginner_ideas.jsonl —
the same «اشترِ الآن» / «اشترِ عند الدعم» the app shows. One position per asset at a time, all its cash.
Each hourly run walks the CLOSED H1 bars since the last one it processed, in time order. At bar t the active idea is the
latest such IDEA recorded at or before the bar's open whose `expires` is after it. With no position:
  BUY_NOW  (first bar after the idea, once per idea)     → buy at that bar's open;
  WAIT_DIP (once per idea, while active)                  → buy when the bar's low reaches buy_at, at min(open, buy_at).
An idea without a target or a cancel level is skipped (nothing to manage it with).
EXITS, bar by bar after the entry bar (the entry bar itself only for the cancel check of a dip fill):
  STOP    low <= cancel level (the idea's `invalid`) → sell everything left at min(open, cancel).  [checked first: a bar
          touching both the stop and the target counts as the stop]
  HALF    high >= target (the idea's sell_at: +0.65 % crypto, +15 USD gold) → sell half at the target; from then on
          the rest is protected at max(cancel, entry) and trails at 1 % under the highest high since the entry.
  TRAIL   after HALF: low <= max(cancel, entry, peak × 0.99) → sell the rest there (or at the open if it gapped below).
FEES, per side: crypto 0.075 % (0.15 % round trip, BNB), gold 1 USD per ounce (2 USD round trip).
NOTHING is optimised: these are the rules the owner approved before any result existed.

FILES. studies/portfolio.jsonl (append-only, hash-chained BUY / SELL lines), studies/portfolio_state.json (cash,
position, last bar per asset), studies/portfolio_stats.json (what the app shows: equity, return, trades, win rate,
max drawdown, last trades, a daily equity curve). The account is virtual: no real order is ever sent.
"""
from __future__ import annotations

import json
from datetime import datetime, timedelta, timezone
from pathlib import Path
from typing import Optional

from ideas import BARS, _append, _load, _ts

ASSETS = ("XAU", "BTC", "ETH", "SOL", "XRP", "BNB", "DOGE")
# the first four are the pre-registered set (2026-12-02). XRP / BNB / DOGE were added by the owner on 2026-12-08
# («نعم» to 1000 USD each, starting that day): same rules, each starts with its own first run, no backfill.
SINCE = {a: "2026-12-08" for a in ASSETS}   # 0.2: every asset starts on the same day

VERSION = "paper-portfolio-0.2"
MAX_LOSS = 0.015           # crypto: the stop is never further than −1.5 % from the entry
GOLD_MAX_LOSS = 25.0       # gold: … nor further than −25 USD per ounce
START_CASH = 1000.0
TRAIL = 0.01
FEE_PCT = 0.00075           # crypto, per side
GOLD_FEE_USD = 1.0          # gold, per ounce per side
IDEAS = Path("studies") / "beginner_ideas.jsonl"
FILE = Path("studies") / "portfolio_02.jsonl"
STATE = Path("studies") / "portfolio_02_state.json"
OLD_STATS = Path("studies") / "portfolio_01_stats.json"   # 0.1, frozen once
STATS = Path("studies") / "portfolio_stats.json"
MIN_IDEAS_VERSION = (0, 5)


def _vnum(v: str) -> tuple:
    try:
        return tuple(int(x) for x in v.rsplit("-", 1)[1].split("."))
    except (IndexError, ValueError, AttributeError):
        return (0,)


def _fmt(t: datetime) -> str:
    return t.strftime("%Y-%m-%dT%H:%M:%SZ")


def fee(asset: str, price: float, units: float) -> float:
    return GOLD_FEE_USD * units if asset == "XAU" else FEE_PCT * price * units


def buy_units(asset: str, cash: float, price: float) -> float:
    """All the cash, fee included."""
    return cash / (price + GOLD_FEE_USD) if asset == "XAU" else cash / (price * (1 + FEE_PCT))


def _ideas(repo: Path, mode: str = "cash") -> dict:
    out = {a: [] for a in ASSETS}
    for e in _load(repo / IDEAS):
        d = e["data"]
        if e["kind"] != "IDEA" or d.get("horizon") != "HOURS" or d.get("mode") != mode:
            continue
        if _vnum(d.get("version", "")) < MIN_IDEAS_VERSION or d.get("asset") not in out:
            continue
        out[d["asset"]].append({"seq": e["seq"], "at": _ts(e["recorded_at"]),
                                "exp": _ts(d["expires"]) if d.get("expires") else _ts(e["recorded_at"]) + timedelta(hours=24),
                                **{k: d.get(k) for k in ("kind", "buy_at", "sell_at", "invalid", "price")}})
    return out


def _fresh_one() -> dict:
    return {"cash": START_CASH, "pos": None, "last_bar": None, "used": []}


def _fresh() -> dict:
    return {a: _fresh_one() for a in ASSETS}


def _sell(repo, lines, st, a, units, price, why, t, now):
    p = st["pos"]
    gross = units * price
    f = fee(a, price, units)
    st["cash"] += gross - f
    cost = p["cost_per_unit"] * units
    pnl = gross - f - cost
    p["units"] -= units
    p["realized"] = p.get("realized", 0.0) + pnl
    _append(repo / FILE, lines, "SELL", {"asset": a, "bar": _fmt(t), "price": round(price, 6), "units": round(units, 8),
                                         "why": why, "pnl_usd": round(pnl, 4), "cash": round(st["cash"], 4),
                                         "idea": p["idea"], "version": VERSION}, now)
    if p["units"] <= 1e-12:
        _append(repo / FILE, lines, "CLOSED", {"asset": a, "idea": p["idea"], "entry": p["entry"],
                                               "pnl_usd": round(p["realized"], 4),
                                               "pnl_pct": round(p["realized"] / p["invested"] * 100, 4),
                                               "opened": p["opened"], "closed": _fmt(t), "why": why,
                                               "version": VERSION}, now)
        st["pos"] = None


def _flipped(pos: dict, holder: list, t: datetime) -> bool:
    """Rule 2 (owner 2026-12-08: «يبيع اذا تحقق ان السعر سينزل»): the analysis for a holder of this asset says «بِع الآن»
    (SELL_REBUY) in a plan recorded AFTER the entry and active at bar t."""
    opened = _ts(pos["opened"])
    act = None
    for i in holder:
        if i["at"] <= t:
            act = i
    return act is not None and act["at"] > opened and act["kind"] == "SELL_REBUY" and act["exp"] > t


def step(repo: Path, lines: list, st: dict, a: str, bar: list, ideas: list, now: datetime,
         holder: Optional[list] = None) -> None:
    t = _ts(bar[0]); o, h, lo = float(bar[1]), float(bar[2]), float(bar[3])
    pos = st["pos"]
    if pos is not None and pos.get("entered_bar") != bar[0] and holder and _flipped(pos, holder, t):
        _sell(repo, lines, st, a, pos["units"], o, "FLIP", t, now)   # at the open of the first bar after the turn
        return
    if pos is not None and pos.get("entered_bar") != bar[0]:
        if lo <= pos["cancel"]:                                   # stop first (a bar touching both counts as the stop)
            _sell(repo, lines, st, a, pos["units"], min(o, pos["cancel"]), "STOP", t, now)
            return
        if h >= pos["target"]:                                    # all of it at the target
            _sell(repo, lines, st, a, pos["units"], max(o, pos["target"]), "TARGET", t, now)
        return
    if pos is not None:
        return
    act = None
    for i in ideas:
        if i["at"] <= t < i["exp"]:
            act = i
    if act is None or act["seq"] in st["used"] or act.get("sell_at") is None or act.get("invalid") is None:
        return
    if act["kind"] == "BUY_NOW":
        price = o
    elif act["kind"] == "WAIT_DIP" and act.get("buy_at") is not None and lo <= act["buy_at"] and act["buy_at"] > act["invalid"]:
        price = min(o, act["buy_at"])
    else:
        return
    if price <= act["invalid"] or price >= act["sell_at"]:
        st["used"].append(act["seq"])
        return
    cancel = max(float(act["invalid"]), price - GOLD_MAX_LOSS if a == "XAU" else price * (1 - MAX_LOSS))
    units = buy_units(a, st["cash"], price)
    invested = st["cash"]
    st["cash"] = 0.0
    st["used"] = (st["used"] + [act["seq"]])[-50:]
    st["pos"] = {"units": units, "entry": price, "cost_per_unit": invested / units, "invested": invested,
                 "target": float(act["sell_at"]), "cancel": cancel, "idea": act["seq"],
                 "opened": _fmt(t), "entered_bar": bar[0]}
    _append(repo / FILE, lines, "BUY", {"asset": a, "bar": _fmt(t), "price": round(price, 6), "units": round(units, 8),
                                        "usd": round(invested, 4), "target": act["sell_at"], "cancel": round(cancel, 6),
                                        "idea_cancel": act["invalid"],
                                        "idea": act["seq"], "idea_kind": act["kind"], "version": VERSION}, now)
    # a dip fill can break its cancel level inside the same bar
    if act["kind"] == "WAIT_DIP" and lo <= cancel:
        _sell(repo, lines, st, a, units, cancel, "STOP", t, now)


OPPS_FROM = "2026-12-08T11:00:00Z"   # 0.2's first run: «كل الفرص» counts the buy ideas from here


def _stop_for(a: str, entry: float, invalid: float) -> float:
    return max(float(invalid), entry - GOLD_MAX_LOSS if a == "XAU" else entry * (1 - MAX_LOSS))


def sell_opportunities(a: str, ideas: list, bars: list, start: str) -> list:
    """The holder side of «كل الفرص» (owner 2026-12-08: «كل فرصة شراء او بيع»): «بِع ثم اشترِ» succeeds when the price
    comes down to the buy-back before rising 1.5 % (25 USD gold) above the sell; «بِع فوق» succeeds when the price
    reaches the sell level before the cancel level."""
    out = []
    t0 = _ts(start)
    for i in ideas:
        if i["at"] < t0 or i["kind"] not in ("SELL_REBUY", "HOLD_SELL_ABOVE") or i.get("sell_at") is None:
            continue
        after = [b for b in bars if _ts(b[0]) >= i["at"]]
        if not after:
            continue
        sell = float(i["sell_at"])
        if i["kind"] == "SELL_REBUY":
            if i.get("buy_at") is None:
                continue
            good, bad = float(i["buy_at"]), sell + GOLD_MAX_LOSS if a == "XAU" else sell * (1 + MAX_LOSS)
            hit = lambda b: float(b[3]) <= good   # noqa: E731
            miss = lambda b: float(b[2]) >= bad   # noqa: E731
        else:
            if i.get("invalid") is None:
                continue
            good, bad = sell, float(i["invalid"])
            hit = lambda b: float(b[2]) >= good   # noqa: E731
            miss = lambda b: float(b[3]) <= bad   # noqa: E731
        why, at = None, None
        for b in after:
            if miss(b):
                why, at = "STOP", b[0]; break
            if hit(b):
                why, at = "TARGET", b[0]; break
        out.append({"at": after[0][0], "side": i["kind"], "entry": round(sell, 6), "target": round(good, 6),
                    "stop": round(bad, 6), "why": why, "exit": None if why is None else round(good if why == "TARGET" else bad, 6),
                    "exit_at": at, "taken": False, "holder": True})
    return out


def opportunities(a: str, ideas: list, bars: list, start: str, taken: set, sells: Optional[list] = None) -> dict:
    """«كل الفرص» (owner 2026-12-08): EVERY buy idea of the asset since `start`, played alone with the account's rules
    (entry like the account; all at the target, or at the capped stop; no time limit) — also those the account missed
    because it was already in a trade. A dip that never came is not an opportunity (nothing was bought)."""
    out = []
    t0 = _ts(start)
    for i in ideas:
        if i["at"] < t0 or i.get("sell_at") is None or i.get("invalid") is None or i["kind"] not in ("BUY_NOW", "WAIT_DIP"):
            continue
        j, entry = None, None
        for k, b in enumerate(bars):
            tb = _ts(b[0])
            if tb < i["at"]:
                continue
            if tb >= i["exp"]:
                break
            if i["kind"] == "BUY_NOW":
                j, entry = k, float(b[1]); break
            if i.get("buy_at") is not None and float(b[3]) <= i["buy_at"] and i["buy_at"] > i["invalid"]:
                j, entry = k, min(float(b[1]), float(i["buy_at"])); break
        if j is None or entry <= i["invalid"] or entry >= i["sell_at"]:
            continue
        stop, target = _stop_for(a, entry, i["invalid"]), float(i["sell_at"])
        why, px, at = None, None, None
        if i["kind"] == "WAIT_DIP" and float(bars[j][3]) <= stop:
            why, px, at = "STOP", stop, bars[j][0]
        else:
            for b in bars[j + 1:]:
                if float(b[3]) <= stop:
                    why, px, at = "STOP", min(float(b[1]), stop), b[0]; break
                if float(b[2]) >= target:
                    why, px, at = "TARGET", max(float(b[1]), target), b[0]; break
        out.append({"at": bars[j][0], "side": "BUY", "entry": round(entry, 6), "target": round(target, 6), "stop": round(stop, 6),
                    "why": why, "exit": None if px is None else round(px, 6), "exit_at": at, "taken": i["seq"] in taken})
    out += sells or []
    out.sort(key=lambda x: x["at"], reverse=True)
    done = [o for o in out if o["why"]]
    hit = sum(1 for o in done if o["why"] == "TARGET")
    return {"list": out[:200], "n": len(out), "target": hit, "stop": len(done) - hit, "open": len(out) - len(done),
            "rate": round(hit / len(done), 3) if done else None}


def stats(repo: Path, lines: list, state: dict, last_close: dict) -> dict:
    closed = [e["data"] for e in lines if e["kind"] == "CLOSED"]
    sells = {}  # (asset, idea) -> the sells of that position, in order (HALF, then the rest)
    for e in lines:
        if e["kind"] == "SELL":
            d = e["data"]
            sells.setdefault((d["asset"], d["idea"]), []).append({"price": d["price"], "why": d["why"], "at": d["bar"]})
    out = {"version": VERSION, "virtual": True, "start_cash_per_asset": START_CASH, "assets": {}, "trades": []}
    tot_eq = 0.0
    for a in ASSETS:
        st = state[a]
        pos = st["pos"]
        px = last_close.get(a)
        eq = st["cash"] + (pos["units"] * px - fee(a, px, pos["units"]) if pos and px else 0.0)
        tot_eq += eq
        cs = [c for c in closed if c["asset"] == a]
        wins = sum(1 for c in cs if c["pnl_usd"] > 0)
        hist = []  # every closed trade of this asset since its start, newest first (2026-12-08)
        for c in reversed(cs):
            ex = sells.get((a, c["idea"]), [])
            hist.append({"opened": c["opened"], "closed": c["closed"], "entry": c["entry"],
                         "exit": ex[-1]["price"] if ex else None, "half_at": next((x["price"] for x in ex if x["why"] == "HALF"), None),
                         "pnl_usd": c["pnl_usd"], "pnl_pct": c["pnl_pct"], "why": c["why"]})
        out["assets"][a] = {"equity": round(eq, 2), "return_pct": round((eq / START_CASH - 1) * 100, 2),
                            "since": SINCE.get(a), "history": hist,
                            "trades": len(cs), "wins": wins, "win_rate": round(wins / len(cs), 3) if cs else None,
                            "open": None if not pos else {"entry": pos["entry"], "units": round(pos["units"], 6),
                                                          "target": pos["target"], "cancel": pos["cancel"],
                                                          "half_sold": bool(pos.get("half_done")), "opened": pos["opened"],
                                                          "price": px}}
    n = len(closed)
    wins = sum(1 for c in closed if c["pnl_usd"] > 0)
    out["total"] = {"equity": round(tot_eq, 2), "start": START_CASH * len(ASSETS),
                    "return_pct": round((tot_eq / (START_CASH * len(ASSETS)) - 1) * 100, 2),
                    "trades": n, "wins": wins, "win_rate": round(wins / n, 3) if n else None,
                    "avg_win_usd": round(sum(c["pnl_usd"] for c in closed if c["pnl_usd"] > 0) / wins, 2) if wins else None,
                    "avg_loss_usd": round(sum(c["pnl_usd"] for c in closed if c["pnl_usd"] <= 0) / (n - wins), 2) if n - wins else None}
    out["trades"] = list(reversed(closed[-30:]))
    # daily equity curve (end of each UTC day the run saw) + max drawdown on it
    prev = []
    p = repo / STATS
    if p.exists():
        try:
            pj = json.loads(p.read_text())
            prev = pj.get("curve", []) if pj.get("version") == VERSION else []   # 0.2 starts its own curve
        except ValueError:
            prev = []
    day = datetime.now(timezone.utc).strftime("%Y-%m-%d")
    curve = [c for c in prev if c["day"] != day] + [{"day": day, "equity": round(tot_eq, 2)}]
    out["curve"] = curve[-400:]
    peak, mdd = 0.0, 0.0
    for c in out["curve"]:
        peak = max(peak, c["equity"])
        mdd = min(mdd, c["equity"] / peak - 1 if peak else 0.0)
    out["total"]["max_drawdown_pct"] = round(mdd * 100, 2)
    return out


def apply(repo: str = ".", now: Optional[datetime] = None) -> dict:
    now = now or datetime.now(timezone.utc)
    rp = Path(repo)
    (rp / "studies").mkdir(exist_ok=True)
    lines = _load(rp / FILE)
    old = rp / "studies" / "portfolio_stats.json"   # keep the last 0.1 numbers once, before 0.2 writes over them
    if not (rp / OLD_STATS).exists() and old.exists():
        try:
            if json.loads(old.read_text()).get("version") == "paper-portfolio-0.1":
                (rp / OLD_STATS).write_text(old.read_text())
        except ValueError:
            pass
    sp = rp / STATE
    state = json.loads(sp.read_text()) if sp.exists() else None
    first = state is None
    if first:
        state = _fresh()
    for a in ASSETS:  # an asset added later starts fresh, from its own first run
        state.setdefault(a, _fresh_one())
    ideas = _ideas(rp)
    hold_ideas = _ideas(rp, "holder")
    last_close = {}
    allbars = {}
    for a in ASSETS:
        f = rp / BARS[a]
        bars = json.loads(f.read_text()) if f.exists() else []
        bars = [b for b in bars if _ts(b[0]) + timedelta(hours=1) <= now]
        if not bars:
            continue
        last_close[a] = float(bars[-1][4])
        st = state[a]
        allbars[a] = bars
        if first or st["last_bar"] is None:
            st["last_bar"] = bars[-1][0]       # start from now: no backfill
            st["start_bar"] = bars[-1][0]
            continue
        for b in bars:
            if b[0] > st["last_bar"]:
                step(rp, lines, st, a, b, ideas[a], now, hold_ideas[a])
                st["last_bar"] = b[0]
    sp.write_text(json.dumps(state, sort_keys=True) + "\n")
    out = stats(rp, lines, state, last_close)
    taken = {e["data"]["idea"] for e in lines if e["kind"] == "BUY"}
    for a in ASSETS:
        if a in out["assets"]:
            start = max(state[a].get("start_bar") or OPPS_FROM, OPPS_FROM)
            out["assets"][a]["opps"] = opportunities(a, ideas[a], allbars.get(a, []), start, taken,
                                                     sell_opportunities(a, hold_ideas[a], allbars.get(a, []), start))
    out["last_run"] = _fmt(now)
    (rp / STATS).write_text(json.dumps(out, indent=1, ensure_ascii=False) + "\n")
    return out


if __name__ == "__main__":
    import sys
    try:
        r = apply(sys.argv[1] if len(sys.argv) > 1 else ".")
        print("portfolio:", r["total"])
    except Exception as e:  # noqa: BLE001  (never blocks the ledger)
        print("portfolio failed:", e)
