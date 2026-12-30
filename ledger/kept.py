#!/usr/bin/env python3
"""kept-1.0 (owner 2026-12-29 «التطبيق يلاحق السعر … ففوت عدة شراءات», «نعم»): the buy level once said stays.

The hours forecast drops a support nearer than the smallest distance (15 USD / 0.65 %) and takes the next one, so the buy level
ran away from the price: gold 3595 → 3589 → 3575 → 3571 on 2026-12-28. Display only, gold and SOL only (keep-level-0.1, two
years hourly: about twice the fills at no worse a mean; BTC and ETH were worse, the others were not tested). Forecasts, the
recorded ideas and «صفقاتنا» (record-1.3, frozen) are not touched: this reads the recorded ideas and writes one more block.

  START  a recorded cash «اشترِ عند X» (VIEW WAIT_DIP). Another one replaces it only when its level is HIGHER (nearer).
  END    the price closed back over it after touching it, went under its zone, reached its other level, or 24 open hours.
  AGAIN  not the same level (within a third of the target distance: gold 5 USD) for 6 open hours after a touch.
"""
from __future__ import annotations

from datetime import datetime, timedelta, timezone
from typing import Optional

ASSETS = ("XAU", "SOL")
HOURS = 24
AGAIN = 6                     # as the record's «same call»; 24 at first: 3593 was not held on 2026-12-29 because 3595 had been touched the day before
LOOK = timedelta(days=6)      # replayed from the record at every run: no state of its own


def _ts(s: str) -> datetime:
    return datetime.fromisoformat(s.replace("Z", "+00:00"))


def step_of(a: str, lv: float) -> float:
    return 15.0 if a == "XAU" else lv * 0.0065


def replay(a: str, ideas: list, bars: list, now: datetime) -> Optional[dict]:
    """[ideas] = the asset's recorded HOURS cash ideas in order; [bars] = its hourly bars [t, o, h, l, c]."""
    t0 = now - LOOK
    rows = [(_ts(e["recorded_at"]), e) for e in ideas]
    rows = [r for r in rows if r[0] <= now]
    bs = [b for b in bars if t0 <= _ts(b[0]) and _ts(b[0]) + timedelta(hours=1) <= now]
    k, used, n, over = None, [], 0, set()   # used: (bar number, level) of the touches; over: ideas whose level ended

    def say(e: dict, t: datetime) -> None:
        nonlocal k
        d = e["data"]
        lv = d.get("level")
        if d.get("kind") != "WAIT_DIP" or d.get("rule") != "VIEW-1.1" or lv is None or _ts(d["expires"]) <= t \
                or e["seq"] in over:
            return
        lv = float(lv)
        if any(n - m < AGAIN and abs(lv - w) < step_of(a, w) / 3 for m, w in used):
            return
        if k is not None and lv <= k["level"] * (1 + 1e-6):
            return
        if k is not None and k["touched"]:
            return
        k = {"seq": e["seq"], "at": e["recorded_at"], "level": lv, "other": d.get("other"), "zone_low": d.get("zone_low"),
             "zone_high": d.get("zone_high"), "invalid": d.get("invalid"), "strength": d.get("strength"),
             "reach": d.get("reach"), "bounce": d.get("bounce"), "price": d.get("price"), "touched": False, "n": n}

    i, cur = 0, None
    while i < len(rows) and rows[i][0] < t0:
        cur = rows[i][1]; i += 1
    for b in bs:
        t = _ts(b[0])
        while i < len(rows) and rows[i][0] <= t:
            cur = rows[i][1]; i += 1
            say(cur, rows[i - 1][0])
        if cur is not None:
            say(cur, t)
        h, lo, c = float(b[2]), float(b[3]), float(b[4])
        n += 1
        if k is None:
            continue
        said = _ts(k["at"]) <= t        # the bar began after the level was said
        if said and lo <= k["level"] and not k["touched"]:
            k["touched"] = True; used.append((n, k["level"]))
        tol = step_of(a, k["level"]) * 0.1
        under = k["zone_low"] is not None and c < float(k["zone_low"]) - tol
        if (k["touched"] and (c > k["level"] + tol or under)) or n - k["n"] >= HOURS or \
                (k["other"] is not None and said and h >= float(k["other"])):
            over.add(k["seq"]); k = None
    while i < len(rows):                # said since the last closed hour
        cur = rows[i][1]; i += 1
        say(cur, rows[i - 1][0])
    if cur is not None:
        say(cur, now)
    return k


def build(lines: list, load_bars, now: datetime) -> dict:
    out = {}
    for a in ASSETS:
        ideas = [e for e in lines if e["kind"] == "IDEA" and e["data"].get("asset") == a
                 and e["data"].get("horizon") == "HOURS" and e["data"].get("mode") == "cash"]
        k = replay(a, ideas, load_bars(a), now)
        if k is None:
            continue
        k.pop("n")
        # does the public record wait at this level too? (its rule is frozen: when not, the app says so)
        d = ideas[-1]["data"]
        k["recorded"] = d.get("kind") == "WAIT_DIP" and d.get("level") is not None and _ts(d["expires"]) > now \
            and abs(float(d["level"]) - k["level"]) <= step_of(a, k["level"]) * 0.1
        out[a] = k
    return out


# ---------------------------------------------------------------- zones-1.0 (owner 2026-12-30, mockup «نعم»)
# «ماذا أفعل؟» without «أملك سيولة / أملك أصلاً»: one buy zone and one sell zone of the hours for everybody. Both come from the
# recorded idea (its level and its other level); display only. [HELD] assets: a zone once said stays, as above — the sell zone
# the same way, mirrored. Every asset: the zone the price has ENTERED stays until the price leaves it (the next idea cannot name
# a level nearer than the smallest distance, so the zone vanished at the moment it mattered).
# zones-1.1 (owner 2026-12-30 16:38, «نعم»: «التطبيق يلاحق السعر مرة اخرى» — a 1.8 $ wide sell zone was passed within the hour and
# silently replaced): a gold zone is WIDTH wide, and a zone the price went THROUGH is reported for BROKEN hours (out["broken"]).
WIDTH = {"XAU": 15.0}
BROKEN = 6
LIVE = ("XAU", "BTC", "ETH", "SOL", "XRP", "BNB", "DOGE")
HELD = ASSETS


def side(a: str, ideas: list, bars: list, now: datetime, buy: bool) -> tuple[Optional[dict], Optional[dict]]:
    """The buy ([buy]) or sell zone at [now]. Prices are mirrored for the sell side, so one rule serves both.
    The second value is the last zone the price closed beyond, or None."""
    held, g = a in HELD, (1.0 if buy else -1.0)
    t0 = now - LOOK
    rows = [(_ts(e["recorded_at"]), e) for e in ideas]
    rows = [r for r in rows if r[0] <= now]
    bs = [b for b in bars if t0 <= _ts(b[0]) and _ts(b[0]) + timedelta(hours=1) <= now]
    k, used, n, over, last, broken = None, [], 0, set(), None, None

    def say(e: dict, t: datetime) -> None:
        nonlocal k
        d = e["data"]
        if k is not None and k["touched"]:
            return
        fc, main = d.get("forecast"), None
        lv = None
        if d.get("rule") == "VIEW-1.1" and _ts(d["expires"]) > t and fc in ("UP", "DOWN"):
            main = (fc == "DOWN") == buy
            lv = d.get("level") if main else d.get("other")
        if lv is None:
            if not held:
                k = None
            return
        lv = float(lv)
        tol = step_of(a, lv) * 0.1
        if e["seq"] in over or (last is not None and g * last < g * lv - tol):      # ended, or the price is through it
            return
        if held and any(n - m < AGAIN and abs(lv - w) < step_of(a, w) / 3 for m, w in used):
            return
        if k is not None and (abs(lv - k["level"]) <= 1e-6 * lv or (held and g * lv <= g * k["level"])):
            return
        far = d.get("zone_low" if buy else "zone_high") if main else None
        if a in WIDTH:
            far = lv - g * WIDTH[a]
        k = {"seq": e["seq"], "at": e["recorded_at"], "level": lv, "far": far, "touched": False,
             "strength": d.get("strength") if main else None, "n": n}

    i, cur = 0, None
    while i < len(rows) and rows[i][0] < t0:
        cur = rows[i][1]; i += 1
    for b in bs:
        t = _ts(b[0])
        while i < len(rows) and rows[i][0] <= t:
            cur = rows[i][1]; i += 1
            say(cur, rows[i - 1][0])
        if cur is not None:
            say(cur, t)
        h, lo, last = float(b[2]), float(b[3]), float(b[4])
        n += 1
        if k is None:
            continue
        lv, tol = k["level"], step_of(a, k["level"]) * 0.1
        said = _ts(k["at"]) <= t
        near = g * lo if buy else g * h         # the bar's end toward the zone
        if said and near <= g * lv and not k["touched"]:
            k["touched"] = True; used.append((n, lv))
        far = float(k["far"]) if k["far"] is not None else lv - g * step_of(a, lv) / 3
        c = g * last
        gone = k["touched"] and (c > g * lv + tol or c < g * far - tol)
        if k["touched"] and c < g * far - tol:
            end = t + timedelta(hours=1)
            broken = {"side": "buy" if buy else "sell", "level": lv, "far": far, "at": end.strftime("%Y-%m-%dT%H:%M:%SZ")}
        old = held and n - k["n"] >= HOURS      # reaching the OTHER zone does not end this one: both are on the screen
        if gone or old:
            if held:
                over.add(k["seq"])
            k = None
    while i < len(rows):
        cur = rows[i][1]; i += 1
        say(cur, rows[i - 1][0])
    if cur is not None:
        say(cur, now)
    if k is None:
        return None, broken
    # is a trade of the frozen public record waiting at this level?
    d = ideas[-1]["data"]
    rec = d.get("rule") == "VIEW-1.1" and d.get("forecast") == ("DOWN" if buy else "UP") and d.get("level") is not None \
        and _ts(d["expires"]) > now and abs(float(d["level"]) - k["level"]) <= step_of(a, k["level"]) * 0.1
    return {**{x: k[x] for x in ("seq", "at", "level", "far", "touched", "strength")}, "held": held, "recorded": rec}, broken


def zones(lines: list, load_bars, now: datetime) -> dict:
    out = {}
    for a in LIVE:
        ideas = [e for e in lines if e["kind"] == "IDEA" and e["data"].get("asset") == a
                 and e["data"].get("horizon") == "HOURS" and e["data"].get("mode") == "cash"]
        if not ideas:
            continue
        bars = load_bars(a)
        two = {n: side(a, ideas, bars, now, n == "buy") for n in ("buy", "sell")}
        z = {n: v[0] for n, v in two.items()}
        if z["buy"] and z["sell"] and z["buy"]["level"] >= z["sell"]["level"]:
            # they crossed (one was held through a move): the one the price has not entered goes
            z["sell" if z["buy"]["touched"] else "buy"] = None
        z = {n: v for n, v in z.items() if v}
        gone = [v[1] for v in two.values() if v[1] and now - _ts(v[1]["at"]) <= timedelta(hours=BROKEN)]
        if gone:
            z["broken"] = max(gone, key=lambda b: b["at"])
        if z:
            out[a] = z
    return out
