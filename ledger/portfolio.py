#!/usr/bin/env python3
"""paper-portfolio-0.3 (2026-12-08, owner «نعم») — THE TREND METHOD (research/trend_tranches + research/trend_trail).
  * buy only while the daily market is UP (market.py), at the plan's strong support (WAIT_DIP buy_at of
    beginner-ideas-0.9): half the money; the other half if the price later reaches the plan's buy2_at;
  * no stop loss; at +0.65 % (gold +15 USD) over the average cost nothing is sold: that level becomes a floor and the
    position trails 1.5 % (gold 25 USD) under the highest high, sold on an H1 close at or under max(floor, trail);
  * the daily market turning DOWN sells everything at the next H1 open (TURN);
  * all seven assets start together with the first 0.3 run; no backfill. Lines: studies/portfolio_03.jsonl
    (0.2 stays frozen in studies/portfolio_02.jsonl, its last stats in studies/portfolio_02_stats.json).

(0.2 text, kept for the history:) paper-portfolio-0.2 (2026-12-08) — ONE set of rules for «صفقاتنا» and «ماذا لو اتبعت التطبيق» (owner: «نعم»).
Changes from 0.1 (whose lines stay frozen in studies/portfolio.jsonl, final stats in studies/portfolio_01_stats.json):
  * sell EVERYTHING at the target (no half + trailing) — the way the owner trades (+0.65 % crypto, +15 USD gold);
  * stop = the idea's cancel level, but never further than −1.5 % (crypto) / −25 USD (gold) from the entry;
  * no time limit (owner, 2026-12-08 12:10, before 0.2 made any trade): a trade ends only at the target or the stop;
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
SINCE = {a: "2026-12-09" for a in ASSETS}   # 0.3: every asset starts with the first run of the trend method

VERSION = "paper-portfolio-0.3"
TREND_RULE = "TREND-0.9"
VIEW_RULE = "VIEW-1.1"       # beginner-ideas-1.1: one forecast; the account buys its DOWN cash plans (WAIT_DIP)
SIGNAL_RULE = "SIGNAL-1.0"   # beginner-ideas-1.0: the account buys the same «شراء ثم بيع» opportunities, its own way
PARTS = 2
TARGET_PCT, GOLD_TARGET_USD = 0.0065, 15.0
TRAIL_PCT, GOLD_TRAIL_USD = 0.015, 25.0
MAX_LOSS = 0.015           # crypto: the stop is never further than −1.5 % from the entry
GOLD_MAX_LOSS = 25.0       # gold: … nor further than −25 USD per ounce
START_CASH = 1000.0
TRAIL = 0.01
FEE_PCT = 0.00075           # crypto, per side
GOLD_FEE_USD = 1.0          # gold, per ounce per side
IDEAS = Path("studies") / "beginner_ideas.jsonl"
FILE = Path("studies") / "portfolio_03.jsonl"
STATE = Path("studies") / "portfolio_03_state.json"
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
                                **{k: d.get(k) for k in ("kind", "buy_at", "sell_at", "invalid", "price", "rule", "buy2_at",
                                                         "market")}})
    return out


def _fresh_one() -> dict:
    return {"cash": START_CASH, "pos": None, "last_bar": None, "used": []}


def _fresh() -> dict:
    return {a: _fresh_one() for a in ASSETS}


def _sell(repo, lines, st, a, price, why, t, now):
    """Sell the whole position (0.3: never a part)."""
    p = st["pos"]
    units = p["units"]
    gross = units * price
    f = fee(a, price, units)
    st["cash"] += gross - f
    pnl = gross - f - p["invested"]
    _append(repo / FILE, lines, "SELL", {"asset": a, "bar": _fmt(t), "price": round(price, 6), "units": round(units, 8),
                                         "why": why, "pnl_usd": round(pnl, 4), "cash": round(st["cash"], 4),
                                         "idea": p["idea"], "version": VERSION}, now)
    _append(repo / FILE, lines, "CLOSED", {"asset": a, "idea": p["idea"], "entry": round(p["avg"], 6),
                                           "buys": p["buys"], "parts": len(p["buys"]),
                                           "pnl_usd": round(pnl, 4), "pnl_pct": round(pnl / p["invested"] * 100, 4),
                                           "opened": p["opened"], "closed": _fmt(t), "why": why, "version": VERSION}, now)
    st["pos"] = None


def _buy(repo, lines, st, a, price, money, act, t, bar, now):
    units = buy_units(a, money, price)
    st["cash"] -= money
    p = st["pos"]
    if p is None:
        p = st["pos"] = {"units": 0.0, "invested": 0.0, "buys": [], "idea": act["seq"], "opened": _fmt(t),
                         "buy2": act.get("buy2_at") or (price - 25.0 if a == "XAU" else price * 0.985), "floor": None, "peak": None}
    p["units"] += units
    p["invested"] += money
    p["cost_px"] = p.get("cost_px", 0.0) + units * price
    p["buys"].append({"price": round(price, 6), "bar": _fmt(t), "idea": act["seq"]})
    p["avg"] = p["cost_px"] / p["units"]          # average price paid per unit (fees apart)
    p["entered_bar"] = bar[0]
    st["used"] = (st["used"] + [act["seq"]])[-50:]
    _append(repo / FILE, lines, "BUY", {"asset": a, "bar": _fmt(t), "price": round(price, 6), "units": round(units, 8),
                                        "usd": round(money, 4), "part": len(p["buys"]), "idea": act["seq"],
                                        "idea_kind": act["kind"], "version": VERSION}, now)


def target_of(a: str, avg: float) -> float:
    return avg + GOLD_TARGET_USD if a == "XAU" else avg * (1 + TARGET_PCT)


def trail_of(a: str, peak: float) -> float:
    return peak - GOLD_TRAIL_USD if a == "XAU" else peak * (1 - TRAIL_PCT)


def step(repo: Path, lines: list, st: dict, a: str, bar: list, ideas: list, now: datetime,
         up: Optional[bool] = None) -> None:
    """One closed H1 bar, the trend method (0.3). `up` = the daily market of that day (None = not known)."""
    t = _ts(bar[0]); o, h, lo, c = float(bar[1]), float(bar[2]), float(bar[3]), float(bar[4])
    pos = st["pos"]
    if pos is not None and pos.get("entered_bar") != bar[0]:
        if up is False:                                            # the market turned down: sell everything
            _sell(repo, lines, st, a, o, "TURN", t, now)
            return
        if pos["floor"] is not None:                              # after the target: trail under the highest high
            pos["peak"] = max(pos["peak"], h)
            if c <= max(pos["floor"], trail_of(a, pos["peak"])):
                _sell(repo, lines, st, a, c, "TRAIL", t, now)
                return
        elif h >= target_of(a, pos["avg"]):                       # the target: keep it as a floor, do not sell
            pos["floor"] = target_of(a, pos["avg"])
            pos["peak"] = h
    if up is not True:
        return
    act = None
    for i in ideas:
        if i["at"] <= t < i["exp"]:
            act = i
    pos = st["pos"]
    if pos is None:
        if act is None or act["seq"] in st["used"] or act.get("kind") != "WAIT_DIP" or act.get("buy_at") is None \
                or act.get("rule") not in (TREND_RULE, SIGNAL_RULE, VIEW_RULE) or not (lo <= act["buy_at"]):
            return
        _buy(repo, lines, st, a, min(o, float(act["buy_at"])), st["cash"] / PARTS, act, t, bar, now)
    elif len(pos["buys"]) < PARTS and pos["floor"] is None and pos.get("buy2") is not None \
            and pos.get("entered_bar") != bar[0] and lo <= pos["buy2"]:
        _buy(repo, lines, st, a, min(o, float(pos["buy2"])), st["cash"], {"seq": pos["idea"], "kind": "PART2"}, t, bar, now)


OPPS_FROM = "2026-12-09T09:00:00Z"   # 1.0: «كل الفرص» counts the opportunities (beginner-ideas-1.0) from here   # 0.2's first run: «كل الفرص» counts the buy ideas from here


def _stop_for(a: str, entry: float, invalid: float) -> float:
    return max(float(invalid), entry - GOLD_MAX_LOSS if a == "XAU" else entry * (1 - MAX_LOSS))


def _signal_sell(a: str, i: dict, bars: list) -> Optional[dict]:
    """1.0: «🔴 بيع ثم شراء» — sold when the price reached sell_at during the plan; WIN = the buy-back level first,
    FAIL = the cancel level above first."""
    j = next((k for k, b in enumerate(bars) if i["at"] <= _ts(b[0]) < i["exp"] and float(b[2]) >= float(i["sell_at"])), None)
    if j is None:
        return None
    sell, back, bad = float(i["sell_at"]), float(i["buy_at"]), float(i["invalid"])
    why, at = ("STOP", bars[j][0]) if float(bars[j][2]) >= bad else (None, None)
    for b in bars[j + 1:]:
        if why:
            break
        if float(b[2]) >= bad:
            why, at = "STOP", b[0]
        elif float(b[3]) <= back:
            why, at = "TARGET", b[0]
    return {"at": bars[j][0], "side": "SELL_REBUY", "entry": round(sell, 6), "target": round(back, 6), "stop": round(bad, 6),
            "why": why, "exit": None if why is None else round(back if why == "TARGET" else bad, 6), "exit_at": at,
            "taken": False, "holder": True, "asset": a}


def sell_opportunities(a: str, ideas: list, bars: list, start: str) -> list:
    """The holder side of «كل الفرص» (owner 2026-12-08: «كل فرصة شراء او بيع»): «بِع ثم اشترِ» succeeds when the price
    comes down to the buy-back before rising 1.5 % (25 USD gold) above the sell; «بِع فوق» succeeds when the price
    reaches the sell level before the cancel level."""
    out = []
    t0 = _ts(start)
    for i in ideas:
        if i.get("rule") == SIGNAL_RULE:
            if i["at"] >= t0 and i["kind"] == "SELL_REBUY" and None not in (i.get("sell_at"), i.get("buy_at"), i.get("invalid")):
                o = _signal_sell(a, i, bars)
                if o:
                    out.append(o)
            continue
        if i.get("rule") in (TREND_RULE, VIEW_RULE):
            continue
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


def _trend_opp(a: str, i: dict, bars: list, up: dict, taken: set) -> Optional[dict]:
    """0.3: a trend-method buy plan alone — bought when the price reached buy_at during the plan; it SUCCEEDS when the
    price then reaches the first target (+0.65 %, gold +15 USD), FAILS when the daily market turns DOWN first."""
    j = next((k for k, b in enumerate(bars) if i["at"] <= _ts(b[0]) < i["exp"] and float(b[3]) <= float(i["buy_at"])), None)
    if j is None:
        return None
    entry = min(float(bars[j][1]), float(i["buy_at"]))
    tg = target_of(a, entry)
    why, at, px = None, None, None
    for b in bars[j + 1:]:
        if up.get(b[0][:10]) is False:
            why, at, px = "STOP", b[0], float(b[1]); break
        if float(b[2]) >= tg:
            why, at, px = "TARGET", b[0], tg; break
    return {"at": bars[j][0], "side": "BUY", "entry": round(entry, 6), "target": round(tg, 6), "stop": None, "why": why,
            "exit": None if px is None else round(px, 6), "exit_at": at, "taken": i["seq"] in taken}


def opportunities(a: str, ideas: list, bars: list, start: str, taken: set, sells: Optional[list] = None,
                  up: Optional[dict] = None) -> dict:
    """«كل الفرص» (owner 2026-12-08): EVERY buy idea of the asset since `start`, played alone with the account's rules
    (entry like the account; all at the target, or at the capped stop; no time limit) — also those the account missed
    because it was already in a trade. A dip that never came is not an opportunity (nothing was bought)."""
    out = []
    t0 = _ts(start)
    for i in ideas:
        if i.get("rule") == TREND_RULE:
            if i["at"] >= t0 and i["kind"] == "WAIT_DIP" and i.get("buy_at") is not None:
                o = _trend_opp(a, i, bars, up or {}, taken)
                if o:
                    out.append(o)
            continue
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
        stop = float(i["invalid"]) if i.get("rule") in (SIGNAL_RULE, VIEW_RULE) else _stop_for(a, entry, i["invalid"])
        target = float(i["sell_at"])
        why, px, at = None, None, None
        if i["kind"] == "WAIT_DIP" and float(bars[j][3]) <= stop:
            why, px, at = "STOP", stop, bars[j][0]
        else:
            for b in bars[j + 1:]:
                if float(b[3]) <= stop:
                    why, px, at = "STOP", min(float(b[1]), stop), b[0]; break
                if float(b[2]) >= target:
                    why, px, at = "TARGET", max(float(b[1]), target), b[0]; break
        out.append({"at": bars[j][0], "side": "BUY", "asset": a, "entry": round(entry, 6), "target": round(target, 6), "stop": round(stop, 6),
                    "why": why, "exit": None if px is None else round(px, 6), "exit_at": at, "taken": i["seq"] in taken})
    out += sells or []
    out.sort(key=lambda x: x["at"], reverse=True)
    done = [o for o in out if o["why"]]
    hit = sum(1 for o in done if o["why"] == "TARGET")
    return {"list": out[:200], "n": len(out), "target": hit, "stop": len(done) - hit, "open": len(out) - len(done),
            "rate": round(hit / len(done), 3) if done else None}


def stats(repo: Path, lines: list, state: dict, last_close: dict, mstate: Optional[dict] = None) -> dict:
    mstate = mstate or {}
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
                         "exit": ex[-1]["price"] if ex else None, "half_at": None, "buys": c.get("buys") or [],
                         "pnl_usd": c["pnl_usd"], "pnl_pct": c["pnl_pct"], "why": c["why"]})
        out["assets"][a] = {"equity": round(eq, 2), "return_pct": round((eq / START_CASH - 1) * 100, 2),
                            "since": (st.get("start_bar") or "")[:10] or SINCE.get(a), "history": hist,
                            "trades": len(cs), "wins": wins, "win_rate": round(wins / len(cs), 3) if cs else None,
                            "market": (mstate.get(a) or {}).get("up"),
                            "open": None if not pos else {"entry": round(pos["avg"], 6), "units": round(pos["units"], 6),
                                                          "target": round(target_of(a, pos["avg"]), 6), "cancel": None,
                                                          "floor": None if pos["floor"] is None else round(
                                                              max(pos["floor"], trail_of(a, pos["peak"])), 6),
                                                          "peak": pos.get("peak"), "buys": pos["buys"], "buy2": pos.get("buy2"),
                                                          "half_sold": False, "opened": pos["opened"], "price": px}}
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
    old = rp / "studies" / "portfolio_stats.json"   # keep the last numbers of an older version once, before overwriting
    if old.exists():
        try:
            ov = json.loads(old.read_text()).get("version", "")
            keep = rp / "studies" / f"portfolio_{ov.rsplit('-', 1)[-1].replace('.', '')}_stats.json"
            if ov and ov != VERSION and not keep.exists():
                keep.write_text(old.read_text())
        except ValueError:
            pass
    try:
        import market as MK
        daily = MK.load_daily(rp)
        ups = {a: MK.up_by_day(daily.get(a, [])) for a in ASSETS}
        mstate = MK.load_state(rp)
    except Exception:  # noqa: BLE001 — no market data: nothing is bought, nothing turns
        ups, mstate = {a: {} for a in ASSETS}, {}
    sp = rp / STATE
    state = json.loads(sp.read_text()) if sp.exists() else None
    first = state is None
    if first:
        state = _fresh()
    for a in ASSETS:  # an asset added later starts fresh, from its own first run
        state.setdefault(a, _fresh_one())
    ideas = _ideas(rp)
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
                step(rp, lines, st, a, b, ideas[a], now, ups.get(a, {}).get(b[0][:10]))
                st["last_bar"] = b[0]
    sp.write_text(json.dumps(state, sort_keys=True) + "\n")
    out = stats(rp, lines, state, last_close, mstate)
    taken = {e["data"]["idea"] for e in lines if e["kind"] == "BUY"}
    hold_ideas = _ideas(rp, "holder")
    for a in ASSETS:
        if a in out["assets"]:
            start = max(state[a].get("start_bar") or OPPS_FROM, OPPS_FROM)
            out["assets"][a]["opps"] = opportunities(a, ideas[a], allbars.get(a, []), start, taken,
                                                     sell_opportunities(a, hold_ideas[a], allbars.get(a, []), start),
                                                     ups.get(a, {}))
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
