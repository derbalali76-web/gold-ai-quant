"""The app's opportunity rule for a trader with cash, HOURS card (beginner-ideas-0.5.1), used only to WAKE phones.

Owner 2026-12-05: «كلما ظهرت فرصة للشراء يوقظ الخادم الهاتف». The server never sends the idea itself: when this rule
turns BUY_NOW it sends a silent «check» and the phone computes and writes the notification as before.
decide / at_support below are a verbatim copy of ledger/ideas.py (itself a copy of SimpleAdvice.kt);
tests/test_v50_push_buy_wake.py checks the copy against the ledger on many inputs.
"""
from __future__ import annotations

from typing import Optional

GOLD_MIN_GAP_USD, CRYPTO_MIN_GAP_PCT = 15.0, 0.0065
ATR_GAP_K, ATR_INV_K = 1.0, 1.5
FOLLOWS_BTC = ("ETH", "SOL", "XRP", "BNB", "DOGE")
CRYPTO = ("BTC", "ETH", "SOL", "XRP", "BNB", "DOGE")
BUYERS_MIN = 0.5
HIGH, LOW = 0.66, 0.25


def trend_code(d: Optional[str]) -> Optional[str]:
    return {"UP": "UP", "DOWN": "DOWN", "SIDEWAYS": "SIDEWAYS", "NEUTRAL": "SIDEWAYS"}.get(d or "")


def decide(trend: Optional[str], price: Optional[float], supports: list, resistances: list, hold: bool,
           asset: str = "XAU", atr: Optional[float] = None, btc_trend: Optional[str] = None,
           buy_pressure: Optional[float] = None, zones: Optional[list] = None) -> dict:
    none = {"kind": "NONE", "buy_at": None, "sell_at": None, "invalid": None, "position": None}
    if price is None:
        return none
    p = float(price)
    below = [x for x in supports if x < p]
    above = [x for x in resistances if x > p]
    gap = max(GOLD_MIN_GAP_USD if asset == "XAU" else p * CRYPTO_MIN_GAP_PCT, ATR_GAP_K * (atr or 0.0))
    s = max(below) if below else (p - gap if supports else None)   # 0.5.1: never a level on the wrong side
    r = min(above) if above else (p + gap if resistances else None)
    if s is None or r is None or r <= s:
        return none
    pos = min(1.0, max(0.0, (p - s) / (r - s)))
    high, low = pos > HIGH, pos < LOW
    lower = [x for x in supports if x < s]
    inv = max(lower) if lower else (s - ATR_INV_K * atr if atr and atr > 0 else s * 0.985)
    btc_down = asset in FOLLOWS_BTC and trend_code(btc_trend) == "DOWN"
    sellers = asset in CRYPTO and buy_pressure is not None and buy_pressure < BUYERS_MIN
    d = trend_code(trend)
    I = lambda k, b, se, i: {"kind": k, "buy_at": b, "sell_at": se, "invalid": i, "position": round(pos, 4)}  # noqa: E731
    if not hold and zones is not None:
        z = at_support(trend, p, zones, asset, atr, btc_down, sellers, pos)
        if z is not None:
            return z
    if not hold:
        if d == "UP" and not high and btc_down:
            return dict(I("WAIT_DIP", s, r, inv), note="BTC_DOWN")
        if d == "UP" and not high and sellers:
            return dict(I("WAIT_DIP", s, r, inv), note="SELLERS")
        if d == "UP" and not high:
            return I("BUY_NOW", p, r, inv)
        if d == "UP":
            return I("WAIT_DIP", s, r, inv)
        if d == "SIDEWAYS" and low and btc_down:
            return dict(I("WAIT_DIP", s, r, inv), note="BTC_DOWN")
        if d == "SIDEWAYS" and low and sellers:
            return dict(I("WAIT_DIP", s, r, inv), note="SELLERS")
        if d == "SIDEWAYS" and low:
            return I("BUY_NOW", p, r, inv)
        return I("WAIT", s, None, inv)
    # sell now and buy back at s only when the gap covers the minimum; otherwise hold (same as SimpleAdvice.kt)
    gap_ok = (p - s) >= max(GOLD_MIN_GAP_USD if asset == "XAU" else p * CRYPTO_MIN_GAP_PCT, ATR_GAP_K * (atr or 0.0))
    sell_rebuy = lambda: I("SELL_REBUY", s, p, None) if gap_ok else I("HOLD_SELL_ABOVE", None, r, inv)  # noqa: E731
    if d == "UP" and high:
        return sell_rebuy()
    if d == "UP":
        return I("HOLD_SELL_ABOVE", None, r, inv)
    if low:
        return I("HOLD_SELL_ABOVE", None, r, inv)
    if d == "DOWN":
        return sell_rebuy()
    if high:
        return sell_rebuy()
    return I("HOLD_SELL_ABOVE", None, r, inv)


STRONG_TESTS, STRONG_TFS = 3, 2
BOUNCE = {True: (0.60, 0.30), False: (0.46, 0.53)}
AT_ZONE_ATR, BREAK_ATR = 0.25, 0.5
REACH = ((0.0, 1.0), (0.25, 0.93), (0.5, 0.86), (0.75, 0.80), (1.0, 0.74), (1.5, 0.62), (2.0, 0.52), (2.5, 0.44),
         (3.0, 0.37), (4.0, 0.25), (5.0, 0.16), (6.0, 0.11))


def reach_prob(k: float) -> float:
    if k <= 0:
        return 1.0
    for (k0, p0), (k1, p1) in zip(REACH, REACH[1:]):
        if k <= k1:
            return p0 + (k - k0) / (k1 - k0) * (p1 - p0)
    return REACH[-1][1] * REACH[-1][0] / k


def at_support(trend, p: float, zones: list, asset: str, atr, btc_down: bool, sellers: bool, pos) -> Optional[dict]:
    """Copy of SimpleAdvice.atSupport (0.5)."""
    if not atr or atr <= 0:
        return None
    zs = []
    for z in zones or []:
        try:
            pr = float(z["price"]); lo = min(float(z["zone_low"]), pr); hi = max(float(z["zone_high"]), pr)
            zs.append({"price": pr, "lo": lo, "hi": hi,
                       "strong": int(z.get("tests") or 0) >= STRONG_TESTS and len(z.get("timeframes") or []) >= STRONG_TFS})
        except (KeyError, TypeError, ValueError):
            continue
    below = sorted([z for z in zs if z["lo"] < p], key=lambda z: -z["hi"])
    if not below:
        return None
    reach_of = lambda z: 1.0 if (p - z["hi"]) / atr <= AT_ZONE_ATR else reach_prob((p - z["hi"]) / atr)  # noqa: E731
    sup = max(below, key=lambda z: reach_of(z) * BOUNCE[z["strong"]][0])   # first max = nearer on ties
    inv = sup["lo"] - BREAK_ATR * atr
    bounce, brk = BOUNCE[sup["strong"]]
    dist = (p - sup["hi"]) / atr
    at = dist <= AT_ZONE_ATR
    reach = 1.0 if at else reach_prob(dist)
    tgt = lambda b: b + GOLD_MIN_GAP_USD if asset == "XAU" else b * (1 + CRYPTO_MIN_GAP_PCT)  # noqa: E731
    extra = {"strong": sup["strong"], "support_price": sup["price"], "p_reach": round(reach, 4), "p_bounce": bounce,
             "p_break": brk}
    pz = None if pos is None else round(pos, 4)
    I = lambda k, b, se, note=None: dict({"kind": k, "buy_at": b, "sell_at": se, "invalid": inv, "position": pz,  # noqa: E731
                                          **extra}, **({"note": note} if note else {}))
    d = trend_code(trend)
    if d == "DOWN":
        return I("WAIT", sup["hi"], None)
    if d in ("UP", "SIDEWAYS"):
        if not at:
            return I("WAIT_DIP", sup["hi"], tgt(sup["hi"]))
        if btc_down:
            return I("WAIT_DIP", sup["hi"], tgt(sup["hi"]), "BTC_DOWN")
        if sellers:
            return I("WAIT_DIP", sup["hi"], tgt(sup["hi"]), "SELLERS")
        return I("BUY_NOW", p, tgt(p))
    return None


def cash_hours_idea(a: str, snap: dict, btc_snap: Optional[dict] = None) -> Optional[dict]:
    """The idea a trader with cash sees on the HOURS card, from a public snapshot (same inputs as ledger record())."""
    if not snap or snap.get("price") is None or snap.get("market_closed"):
        return None
    o = next((x for x in snap.get("outlooks") or [] if x.get("horizon") == "HOURS"), None)
    if o is None:
        return None
    atr = snap.get("atr_h1")
    atr = float(atr) if isinstance(atr, (int, float)) and atr > 0 else None
    btc = next((x.get("trend") for x in (btc_snap or {}).get("outlooks") or [] if x.get("horizon") == "HOURS"), None)
    bp = snap.get("buy_pressure_4h")
    bp = float(bp) if isinstance(bp, (int, float)) else None
    return decide(o.get("trend"), snap["price"], [float(x) for x in o.get("supports") or []],
                  [float(x) for x in o.get("resistances") or []], False, a, atr,
                  btc if a in FOLLOWS_BTC else None, bp, o.get("support_zones"))
