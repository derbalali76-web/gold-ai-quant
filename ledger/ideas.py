#!/usr/bin/env python3
"""beginner-ideas-0.1 — the public record of the app's «ماذا أفعل؟» ideas and of what happened after each one.

PRE-REGISTERED 2026-11-23 (owner request), before any idea was recorded or scored. Nothing below is changed after
results exist; a new version gets a new name.

WHAT IS RECORDED. Every hourly run, for each asset (XAU, BTC, ETH, SOL), each horizon (HOURS, WEEK, MONTH) and each
mode (cash, holder), the idea the app's rule gives (`decide`, a line-by-line copy of android SimpleAdvice.kt) from the
server's public snapshot: price, the horizon's nearest supports / resistances, the horizon's trend. A new IDEA is
recorded for a key (asset, horizon, mode) only when that key has no idea still inside its window, so ideas are a
time sample of what the app showed (one per window), never a choice made after seeing prices. No idea is recorded
when the snapshot is stale (> 2 h), the market is closed, the trend field is missing, or the rule gives NONE.
Windows: HOURS 24 h, WEEK 168 h, MONTH 720 h. Records are append-only and hash-chained; nothing is edited later.

HOW EACH IDEA IS SCORED (closed H1 bars after recording, through the window; a limit fills at its level or a better
open; a stop fills at its level or a worse open; a bar touching both target and stop counts as the stop).
Fees f per side: XAU 0.05 %, BTC 0.16 %, ETH 0.16 %, SOL 0.22 %. Each idea is compared with the obvious alternative.
  cash · BUY_NOW          buy at p0; sell at the target R or at the cancel level, else value at the last close.
                          alternative: stay in cash (0 %).                          metric: return % of the dollar
  cash · WAIT_DIP         limit buy at S; once bought, same exits as BUY_NOW; never filled = stayed in cash (0 %).
                          alternative: buy at p0 and hold to the last close.        metric: return %
  cash · WAIT             stay in cash (0 %).  alternative: buy at p0 and hold.     metric: return %
  holder · HOLD_SELL_ABOVE keep; sell at R if reached (then cash). alternative: sell now at p0.  metric: units after
                          fees valued at the last close (1 unit = kept)
  holder · SELL_REBUY     sell at p0, limit buy back at S; never reached = buy back at the last close (counted, and
                          flagged ROSE_NO_RETURN if the price went above p0).  alternative: keep (1 unit). metric: units
edge = idea − alternative (percentage points). SUCCESS when edge > 0 (WAIT: when edge >= 0).

VERDICT per idea kind (all assets and horizons together, and per horizon), shown only with n >= 30 scored ideas:
  USEFUL when mean edge > 0 AND success rate >= 50 %; otherwise NOT_USEFUL; below 30: INSUFFICIENT.
  Ideas of different horizons overlap in time; that is reported, not corrected. USEFUL is evidence to keep watching,
  not a proven edge. Standard library only.

ADDENDUM 2026-11-26 (owner: «نفذ كل ما ذكرته», before any 0.3 idea was recorded): version beginner-ideas-0.3.
Records made under 0.1 / 0.2 stay as they are and keep being scored under their own rule; verdicts are reported per
version (the top-level verdicts are the current version's). The 0.3 rule (same as SimpleAdvice.kt) adds:
  ATR       atr = the snapshot's atr_h1 (the decision's hourly range). Sell-and-rebuy gap = max(owner floor, 1 ATR).
            Cancel level when there is no lower support = support − 1.5 ATR (0.2: support × 0.985).
  BTC       ETH / SOL: a cash BUY_NOW becomes WAIT_DIP (buy near the support, same target) while BTC's trend on the
            same horizon (from the same run's BTC snapshot) is DOWN. The idea that would have been shown without the
            filter is stored as `shadow` and scored the same way, so the filter is measured: «btc_filter» in the
            stats compares the shown ideas with their shadows (n, mean edge of each, share where the filter did better).
  Not scored (display only, as the conflict filter): the major-event hold and the crypto crowding / weekend notes.

ADDENDUM 2026-11-27 (owner, after research entry-0.1; before any 0.4 idea was recorded): beginner-ideas-0.4.
  BUYERS    BTC / ETH / SOL: a cash BUY_NOW becomes WAIT_DIP (buy near the support, same target) with note SELLERS
            when the snapshot's buy_pressure_4h (taker-buy share of the last 4 closed H1 bars' volume) is < 0.5.
            Missing value = no filter. The idea without this filter is stored as `shadow` and scored the same way,
            as for the bitcoin filter; «buyers_filter» in the stats compares them. In entry-0.1 (history 2024-12 →
            2026-11) skipping those buys improved the mean net per trade in both periods (dev −0.06 % vs −0.15 %,
            holdout −0.33 % vs −0.70 %) without making the method profitable.

ADDENDUM 2026-11-29 (owner: «اشتر عند الدعم ويذكر سعر الدعم مع احتمالية وصول السعر لهذا الدعم واحتمالية ارتداده منه»;
  before any 0.5 idea was recorded): beginner-ideas-0.5. HOURS horizon, cash, when the snapshot carries support_zones and
  atr_h1 (copy of SimpleAdvice.atSupport):
  SUPPORT   among the supports below the price, pick the one with the highest p_reach x p_bounce (STRONG = tests >= 3 and
            >= 2 timeframes); ties go to the nearer one. [Before any 0.5 idea was scored the first build picked the
            nearest STRONG support; the owner showed it could be 10 % likely to be reached, so it was changed the same
            day. Ideas recorded with the first build carry no marker; the version stays 0.5.]
            Trend DOWN → WAIT (watch it). Trend UP / SIDEWAYS → price inside the zone or <= 0.25 ATR above its top:
            BUY_NOW at the price (BTC / sellers filters turn it into WAIT_DIP as before); further away: WAIT_DIP at the
            zone top. Target = buy + 0.65 % (gold +15 USD, the owner's take-profit); cancel = zone low − 0.5 ATR.
            Each idea stores p_reach (reach-0.1: P(the low comes down k ATR within 24 h)), p_bounce / p_break
            (support-0.1 holdout: strong 0.60 / 0.30, weak 0.46 / 0.53) and `strong`. «support_buy» in the stats
            compares them with what happened: WAIT_DIP fill rate vs mean p_reach; TARGET-before-STOP share of the filled
            and BUY_NOW ideas vs mean p_bounce, split strong / weak. Outside that case the 0.4 rule is unchanged.

ADDENDUM 2026-12-03 (owner: SOL at 65.24, holder alert «بِع قرب 64.82», a resistance already under the price):
  beginner-ideas-0.5.1. When the price is above every resistance (below every support), the target (support) is no longer
  the farthest level on the wrong side of the price but the price ± the minimum gap (+0.65 % / 15 USD, or 1 ATR if larger).
  Ideas of 0.5 and 0.5.1 are reported by version; the paper portfolio trades both.

ADDENDUM 2026-12-04 (owner: «أضف XRP وBNB وDOGE»): same rule, same version (beginner-ideas-0.5.1), three more assets:
  XRP, BNB, DOGE (Binance spot, filters and minimum gap as ETH / SOL; fee XRP / DOGE 0.22 %, BNB 0.16 %). Their ideas
  start on the first hourly run after this addendum; nothing earlier is reconstructed. Their H1 bars come from the
  server snapshot (closed bars only) and are kept in bars_<asset>_H1.json by keep_bars() below, the same file format as
  the other coins. The overall figures include them from now on; «by_asset» in the stats shows every asset alone,
  so the four original assets' own figures can still be read unchanged. The paper portfolio keeps its four assets.

ADDENDUM 2026-12-06 (owner: «نعم» to «WEEK / MONTH use the hourly ATR for the minimum gap»): beginner-ideas-0.6.
  WEEK and MONTH ideas scale the minimum gap and the cancel level with a daily range, ATR(H1) × √24, instead of
  ATR(H1) (the app does the same: SimpleAdvice.atrFor). HOURS ideas are unchanged. 0.5.1 ideas keep their rule and are
  reported under their own version; nothing is recomputed.

ADDENDUM 2026-12-07 (owner: «نعم» to «replace the fixed chances shown with «اشترِ عند الدعم» by tested ones»; the
  live record had shown p_bounce ≈ 0.57 against 2 targets in 9 trades): beginner-ideas-0.7. The support picked and
  every kind / price / target / cancel level stay exactly as in 0.6; only the three chances recorded and shown with a
  cash HOURS idea of at_support change, when tested evidence exists (chances.py, copied on the phone):
  p_reach  = the app's validated touch model (24 h, qualified assets only: today XAU and ETH) for the buy price, else
             the reach-0.1 curve as before; p_bounce / p_break = the pre-registered next-day table (outcome3-0.1.0,
             usable cells only) for the trade's own stop and target distances in ATR(H1), else the support-0.1
             constants as before. Each idea stores chance_src {reach, bounce} so «support_buy» can be split by source.
"""
from __future__ import annotations

import hashlib
import json
from datetime import datetime, timedelta, timezone
from pathlib import Path
from typing import Optional

VERSION = "beginner-ideas-1.2"  # 1.2 (2026-12-09): any strength, its strength and its tested bounce; 1.1 (2026-12-09): HOURS = one forecast per asset for cash and holder (VIEW-1.1); 1.0 (2026-12-09): HOURS = opportunities at strong levels; 0.9 (2026-12-08): HOURS = the trend method (market.py); 0.8 (2026-12-08): HOURS ideas recorded on every change and after each finish; 0.7 (2026-12-07): tested chances; 0.6 (2026-12-06): WEEK / MONTH gaps from a daily range; 0.5.1 (2026-12-03): no target / support on the wrong side of the price; 0.4 (2026-11-27): buyers filter; 0.5 (2026-11-29): buy at support; 0.2 (2026-11-24): sell-and-rebuy gap 15 USD / 0.65 %; 0.3 (2026-11-26): ATR, BTC filter
GOLD_MIN_GAP_USD, CRYPTO_MIN_GAP_PCT = 15.0, 0.0065
ATR_GAP_K, ATR_INV_K = 1.0, 1.5
FOLLOWS_BTC = ("ETH", "SOL", "XRP", "BNB", "DOGE")
CRYPTO = ("BTC", "ETH", "SOL", "XRP", "BNB", "DOGE")
BUYERS_MIN = 0.5
ASSETS = ("XAU", "BTC", "ETH", "SOL", "XRP", "BNB", "DOGE")
OWN_BARS = ("XRP", "BNB", "DOGE")  # 2026-12-04: bars kept here from the snapshot (ledger.py keeps the other four)
KEEP_H1 = 900
DAY_K = 24 ** 0.5  # 0.6: WEEK / MONTH use ATR(H1) × √24
HORIZONS = {"HOURS": 24, "WEEK": 168, "MONTH": 720}
FEE = {"XAU": 0.0005, "BTC": 0.0016, "ETH": 0.0016, "SOL": 0.0022, "XRP": 0.0022, "BNB": 0.0016, "DOGE": 0.0022}
BARS = {"XAU": "bars_H1.json", "BTC": "bars_BTC_H1.json", "ETH": "bars_ETH_H1.json", "SOL": "bars_SOL_H1.json",
        "XRP": "bars_XRP_H1.json", "BNB": "bars_BNB_H1.json", "DOGE": "bars_DOGE_H1.json"}
HIGH, LOW = 0.66, 0.25
MIN_N = 30
STALE = timedelta(hours=2)
FILE = Path("studies") / "beginner_ideas.jsonl"


# ---------------------------------------------------------------- the app's rule (copy of SimpleAdvice.kt)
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


# ---------------------------------------------------------------- scoring
def _long(bars: list, entry: float, target: Optional[float], stop: Optional[float], f: float) -> tuple[float, str]:
    """Return of 1 dollar bought at `entry` (fee paid), closed at target / stop / last close (fee paid)."""
    for b in bars:
        hit_s = stop is not None and b[3] <= stop
        hit_t = target is not None and b[2] >= target
        if hit_s:
            px = min(stop, b[1])
            return px * (1 - f) / (entry * (1 + f)) - 1, "STOP"
        if hit_t:
            px = max(target, b[1])
            return px * (1 - f) / (entry * (1 + f)) - 1, "TARGET"
    return bars[-1][4] * (1 - f) / (entry * (1 + f)) - 1, "END"


def score(idea: dict, bars: list) -> Optional[dict]:
    """idea: IDEA data. bars: closed H1 bars [t, o, h, l, c] inside the window, oldest first."""
    if not bars:
        return None
    k, p0, f = idea["kind"], idea["price"], FEE[idea["asset"]]
    end = bars[-1][4]
    hold_ret = end * (1 - f) / (p0 * (1 + f)) - 1
    out: dict = {"end_close": end}
    if idea.get("rule") == "VIEW-1.1":   # 1.1: was the forecast right? (level first / the other one first / neither)
        out["forecast"] = finished(idea, bars, None) or "NEITHER"
    if k == "BUY_NOW":
        r, how = _long(bars, p0, idea["sell_at"], idea["invalid"], f)
        out.update(idea_pct=r, alt_pct=0.0, exit=how)
    elif k == "WAIT_DIP":
        S = idea["buy_at"]
        j = next((i for i, b in enumerate(bars) if b[3] <= S), None)
        if j is None:
            out.update(idea_pct=0.0, alt_pct=hold_ret, exit="NOT_FILLED")
        else:
            entry = min(S, bars[j][1])
            rest = bars[j + 1:] or [bars[j]]
            r, how = _long(rest, entry, idea["sell_at"], idea["invalid"], f)
            out.update(idea_pct=r, alt_pct=hold_ret, exit=how)
    elif k == "WAIT":
        out.update(idea_pct=0.0, alt_pct=hold_ret, exit="WAITED")
    elif k == "HOLD_SELL_ABOVE" and idea.get("sell_at") is None:   # 0.9: «احتفظ» while the market is up
        out.update(idea_pct=0.0, alt_pct=0.0, exit="KEPT")
    elif k == "SELL_REBUY" and idea.get("buy_at") is None:         # 0.9: «بِع» because the market turned down
        out.update(idea_pct=0.0, alt_pct=hold_ret, exit="SOLD")
    elif k == "HOLD_SELL_ABOVE":
        R = idea["sell_at"]
        j = next((i for i, b in enumerate(bars) if b[2] >= R), None)
        units = 1.0 if j is None else max(R, bars[j][1]) * (1 - f) / end
        alt = p0 * (1 - f) / end
        out.update(idea_pct=units - 1, alt_pct=alt - 1, exit="KEPT" if j is None else "SOLD_AT_TARGET")
    elif k == "SELL_REBUY":
        S = idea["buy_at"]
        j = next((i for i, b in enumerate(bars) if b[3] <= S), None)
        px = end if j is None else min(S, bars[j][1])
        units = p0 * (1 - f) / (px * (1 + f))
        rose = j is None and max(b[2] for b in bars) > p0
        out.update(idea_pct=units - 1, alt_pct=0.0, exit="REBOUGHT" if j is not None else "NO_REBUY",
                   rose_no_return=rose)
    else:
        return None
    out["edge_pct"] = out["idea_pct"] - out["alt_pct"]
    out["success"] = out["edge_pct"] >= 0 if k == "WAIT" else out["edge_pct"] > 0
    for x in ("idea_pct", "alt_pct", "edge_pct"):
        out[x] = round(100 * out[x], 4)
    return out


def verdict(rows: list[dict]) -> dict:
    n = len(rows)
    if n == 0:
        return {"n": 0, "verdict": "INSUFFICIENT"}
    me = sum(r["edge_pct"] for r in rows) / n
    sr = sum(1 for r in rows if r["success"]) / n
    v = "INSUFFICIENT" if n < MIN_N else ("USEFUL" if me > 0 and sr >= 0.5 else "NOT_USEFUL")
    return {"n": n, "mean_edge_pct": round(me, 3), "success_rate": round(sr, 3), "verdict": v}


# ---------------------------------------------------------------- chain
def _canon(x) -> str:
    return json.dumps(x, sort_keys=True, separators=(",", ":"), ensure_ascii=False)


def _load(p: Path) -> list[dict]:
    lines = [json.loads(x) for x in p.read_text().splitlines() if x.strip()] if p.exists() else []
    prev = "0" * 64
    for i, e in enumerate(lines, 1):
        body = {k: v for k, v in e.items() if k != "hash"}
        if e.get("seq") != i or e.get("prev") != prev or e["hash"] != hashlib.sha256((prev + _canon(body)).encode()).hexdigest():
            raise RuntimeError(f"{p} chain broken at {i}")
        prev = e["hash"]
    return lines


def _append(p: Path, lines: list, kind: str, data: dict, now: datetime) -> None:
    prev = lines[-1]["hash"] if lines else "0" * 64
    x = {"seq": len(lines) + 1, "kind": kind, "recorded_at": now.strftime("%Y-%m-%dT%H:%M:%SZ"), "data": data, "prev": prev}
    x["hash"] = hashlib.sha256((prev + _canon({k: v for k, v in x.items() if k != "hash"})).encode()).hexdigest()
    lines.append(x)
    p.parent.mkdir(parents=True, exist_ok=True)
    with p.open("a") as fh:
        fh.write(_canon(x) + "\n")


def _broken(d: dict, price: float) -> bool:
    """2026-12-21 (gold MONTH «cancel at 1391», owner: «أصلحه»): a recorded level more than 30 % from the price comes from
    broken data (old bars glued to new ones), not from the market; such a plan is re-decided at the next run instead of
    being kept for the day. The broken line stays in the record (append-only) and is scored like any other."""
    for k in ("level", "other", "invalid"):
        v = d.get(k)
        if isinstance(v, (int, float)) and price > 0 and abs(v - price) / price > 0.30:
            return True
    return False


def _ts(s: str) -> datetime:
    return datetime.fromisoformat(s.replace("Z", "+00:00"))


def keep_bars(snaps: dict, repo: Path) -> None:
    """2026-12-04: merge the snapshot's closed H1 bars of the newer coins into bars_<asset>_H1.json."""
    for a in OWN_BARS:
        rows = ((snaps.get(a) or {}).get("bars") or {}).get("H1") or []
        f = repo / BARS[a]
        have = {r[0]: r for r in (json.loads(f.read_text()) if f.exists() else [])}
        n = len(have)
        for r in rows:
            if not isinstance(r, list) or len(r) != 5:
                continue
            try:
                t = _ts(r[0]).astimezone(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
                have[t] = [t] + [float(x) for x in r[1:]]
            except (TypeError, ValueError):
                continue
        if len(have) != n or (have and not f.exists()):
            keep = [have[k] for k in sorted(have)][-KEEP_H1:]
            f.write_text(json.dumps(keep, separators=(",", ":")), encoding="utf-8")


# ADDENDUM 2026-12-08 (owner: «اريد ان يسجل كل فرصة شراء او بيع … واذا نجحت الفكرة قبل انتهاء الساعة يبحث عن فرصة
# اخرى»), beginner-ideas-0.8, HOURS only (WEEK / MONTH keep one idea per window): at every run (about three an hour) a
# new idea is recorded for (asset, mode) when there is no active one, when the active one FINISHED (its target or its
# cancel level was reached, or a dip was bought and then finished), or when the analysis CHANGED (another kind, or its
# own level moved by more than a quarter of an hourly range). The new line names the one it replaces. Every idea is still
# scored alone at its own expiry, as before. studies/current_plans.json holds the active plan per asset and mode: the
# app shows exactly that plan, so what the app says is what is recorded.
CHANGE_ATR = 0.25
SKIPPED: dict = {}   # why an asset got no idea this run (printed in the run's log, kept in the stats)
PLANS = Path("studies") / "current_plans.json"


def _bars_since(repo: Path, a: str, t0: datetime) -> list:
    f = repo / BARS[a]
    try:
        bars = json.loads(f.read_text()) if f.exists() else []
    except ValueError:
        return []
    return [b for b in bars if _ts(b[0]) >= t0.replace(minute=0, second=0, microsecond=0)]


def finished(d: dict, bars: list, price: Optional[float]) -> Optional[str]:
    """Has this HOURS idea ended (target / cancel / buy-back reached) on the closed bars since it, or at `price`?"""
    k, buy, sell, inv = d.get("kind"), d.get("buy_at"), d.get("sell_at"), d.get("invalid")
    pts = [(float(b[2]), float(b[3])) for b in bars] + ([(price, price)] if price is not None else [])
    if d.get("rule") == "VIEW-1.1" and d.get("level") is not None:   # 1.1: the forecast level first, or the other one
        lv, ot, down = float(d["level"]), d.get("other"), d.get("forecast") == "DOWN"
        for hi, lo in pts:
            if (lo <= lv) if down else (hi >= lv):
                return "TARGET"
            if ot is not None and ((hi >= float(ot)) if down else (lo <= float(ot))):
                return "STOP"
        return None
    filled = k != "WAIT_DIP" and not (k == "SELL_REBUY" and d.get("rule") == "SIGNAL-1.0")
    for hi, lo in pts:
        if k in ("BUY_NOW", "WAIT_DIP"):
            if not filled:
                if inv is not None and lo <= inv:
                    return "CANCELLED"
                if buy is not None and lo <= buy:
                    filled = True
                    continue
            else:
                if inv is not None and lo <= inv:
                    return "STOP"
                if sell is not None and hi >= sell:
                    return "TARGET"
        elif k == "SELL_REBUY" and d.get("rule") == SIGNAL_RULE:   # 1.0: sold only when the price reached sell_at
            if not filled and sell is not None and hi >= sell:
                filled = True
                if inv is not None and hi >= inv:
                    return "STOP"
                continue
            if filled:
                if inv is not None and hi >= inv:
                    return "STOP"
                if buy is not None and lo <= buy:
                    return "TARGET"
        elif k == "SELL_REBUY":
            if buy is not None and lo <= buy:
                return "TARGET"
            if sell is not None and hi >= _sell_cancel(d):
                return "STOP"
        elif k == "HOLD_SELL_ABOVE":
            if sell is not None and hi >= sell:
                return "TARGET"
            if inv is not None and lo <= inv:
                return "STOP"
    return None


def _sell_cancel(d: dict) -> float:
    """A sell-and-rebuy is wrong when the price goes up instead: 1.5 % (25 USD for gold) above the sell."""
    s = float(d["sell_at"])
    return s + 25.0 if d.get("asset") == "XAU" else s * 1.015


def changed(old: dict, new: dict, atr: Optional[float]) -> bool:
    if old.get("kind") != new.get("kind") or old.get("market") != new.get("market") or old.get("rule") != new.get("rule"):
        return True
    tol = CHANGE_ATR * atr if atr else 0.001 * float(old.get("price") or 0)
    if new.get("rule") == "VIEW-1.1" and (old.get("forecast") != new.get("forecast") or old.get("edge") != new.get("edge")
                                          or old.get("grade") != new.get("grade")
                                          or old.get("strength") != new.get("strength")):   # 1.2: a new strength too
        return True
    if new.get("rule") == "VIEW-1.1":
        return any(old.get(k) is not None and new.get(k) is not None and abs(float(old[k]) - float(new[k])) > tol
                   for k in ("level", "other"))
    keys = {"WAIT_DIP": ("buy_at",), "HOLD_SELL_ABOVE": ("sell_at",), "SELL_REBUY": ("buy_at", "sell_at")}.get(new.get("kind"), ())
    return any(old.get(k) is not None and new.get(k) is not None and abs(float(old[k]) - float(new[k])) > tol for k in keys)


# ADDENDUM 2026-12-08 (owner «نعم», after research trend-tranches-0.1 and trend-trail-0.1), beginner-ideas-0.9, HOURS
# only — THE TREND METHOD. Uses studies/market_state.json (market.py). For a cash user: the daily market DOWN → WAIT
# («لا تشترِ الآن», up_level = the 50-day mean); UP → WAIT_DIP at the top of the nearest STRONG support zone below the
# price (part 1, half the money), buy2_at = the next strong zone at least 1.5 % (gold 25 USD) lower, else exactly that
# far (part 2); sell_at = the first target (+0.65 %, gold +15 USD); no cancel level (no stop loss): after the target the
# account keeps a floor and trails, and sells everything when the daily market turns DOWN. UP without a strong support
# below = WAIT. For a holder: UP → HOLD_SELL_ABOVE without a level («احتفظ»); DOWN → SELL_REBUY without a buy-back
# price («بِع، واشترِ من جديد عند الدعم حين يعود السوق صاعداً»). The hours sell-and-rebuy of 0.8 is gone.
TREND_RULE = "TREND-0.9"


def trend_plan(a: str, holder: bool, price: float, zones: Optional[list], m: Optional[dict]) -> dict:
    base = {"kind": "NONE", "buy_at": None, "sell_at": None, "invalid": None, "position": None, "rule": TREND_RULE}
    if not m:
        return base
    mk = {"market": "UP" if m.get("up") else "DOWN", "up_level": m.get("ma50"), "market_day": m.get("day")}
    if holder:
        if m.get("up"):
            return {**base, "kind": "HOLD_SELL_ABOVE", **mk}
        return {**base, "kind": "SELL_REBUY", "sell_at": float(price), **mk}
    if not m.get("up"):
        return {**base, "kind": "WAIT", **mk}
    strong = sorted((z for z in zones or [] if z.get("zone_high") is not None and float(z["zone_high"]) < price
                     and int(z.get("tests") or 0) >= STRONG_TESTS and len(z.get("timeframes") or []) >= STRONG_TFS),
                    key=lambda z: -float(z["zone_high"]))
    if not strong:
        return {**base, "kind": "WAIT", "note": "NO_STRONG_SUPPORT", **mk}
    b1 = float(strong[0]["zone_high"])
    gap = (lambda x: x - 25.0) if a == "XAU" else (lambda x: x * 0.985)
    b2 = next((float(z["zone_high"]) for z in strong[1:] if float(z["zone_high"]) <= gap(b1)), gap(b1))
    tgt = b1 + 15.0 if a == "XAU" else b1 * 1.0065
    return {**base, "kind": "WAIT_DIP", "buy_at": round(b1, 6), "buy2_at": round(b2, 6), "sell_at": round(tgt, 6),
            "support_price": strong[0].get("price"), **mk}


# ADDENDUM 2026-12-09 (owner «نعم»: «اريد تطبيقا يعطي فرص دخول — شراء ثم بيع، بيع ثم شراء — اعلم المتداول حتى يقرر
# هو»), beginner-ideas-1.0, HOURS only — OPPORTUNITIES. Cash: «🟢 شراء ثم بيع» at the top of the nearest STRONG
# support zone below the price (WAIT_DIP: buy_at = zone top, sell_at = +0.65 % / gold +15 USD, invalid = zone low −
# 0.5 ATR(H1)). Holder: «🔴 بيع ثم شراء» at the bottom of the nearest STRONG resistance zone above (SELL_REBUY:
# sell_at = zone bottom, buy_at = −0.65 % / −15 USD, invalid = zone top + 0.5 ATR); no strong level = WAIT / HOLD.
# Each carries the daily market (market.py) and the tested share from research/break_bounce and research/resistance
# (holdout: the level held / the target came first). The trend method (0.9) stays for the virtual account only.
SIGNAL_RULE = "SIGNAL-1.0"
TESTED = {"BUY": {"XAU": 54.1, "BTC": 51.9, "ETH": 57.5, "SOL": 61.0, "*": 56.2},
          "SELL": {"XAU": 60.0, "BTC": 51.9, "ETH": 53.7, "SOL": 67.0, "*": 58.0}}


def _strong(zs: Optional[list]) -> list:
    return [z for z in zs or [] if z.get("zone_high") is not None and z.get("zone_low") is not None
            and int(z.get("tests") or 0) >= STRONG_TESTS and len(z.get("timeframes") or []) >= STRONG_TFS]


def signal_plan(a: str, holder: bool, price: float, sup_z: Optional[list], res_z: Optional[list], atr: Optional[float],
                m: Optional[dict]) -> dict:
    mk = {"rule": SIGNAL_RULE, "market": None if not m else ("UP" if m.get("up") else "DOWN"),
          "up_level": (m or {}).get("ma50"), "position": None}
    gold = a == "XAU"
    if not atr:
        return {"kind": "NONE", "buy_at": None, "sell_at": None, "invalid": None, **mk}
    if not holder:
        zs = sorted((z for z in _strong(sup_z) if float(z["zone_high"]) < price), key=lambda z: -float(z["zone_high"]))
        if not zs:
            return {"kind": "WAIT", "buy_at": None, "sell_at": None, "invalid": None, **mk}
        z = zs[0]; b = float(z["zone_high"])
        return {"kind": "WAIT_DIP", "buy_at": round(b, 6), "sell_at": round(b + 15.0 if gold else b * 1.0065, 6),
                "invalid": round(float(z["zone_low"]) - 0.5 * atr, 6), "side": "BUY",
                "tested": TESTED["BUY"].get(a, TESTED["BUY"]["*"]), "level_tests": int(z.get("tests") or 0), **mk}
    zs = sorted((z for z in _strong(res_z) if float(z["zone_low"]) > price), key=lambda z: float(z["zone_low"]))
    if not zs:
        return {"kind": "HOLD_SELL_ABOVE", "buy_at": None, "sell_at": None, "invalid": None, **mk}
    z = zs[0]; s_ = float(z["zone_low"])
    return {"kind": "SELL_REBUY", "sell_at": round(s_, 6), "buy_at": round(s_ - 15.0 if gold else s_ * 0.9935, 6),
            "invalid": round(float(z["zone_high"]) + 0.5 * atr, 6), "side": "SELL",
            "tested": TESTED["SELL"].get(a, TESTED["SELL"]["*"]), "level_tests": int(z.get("tests") or 0), **mk}


# ADDENDUM 2026-12-09 (owner «طبق», after research/one_view: the hours trades lose after fees, the forecast «which strong
# level first» was right 63–67 % in the holdout), beginner-ideas-1.1, HOURS only — ONE FORECAST PER ASSET. Owner: «يجب ان
# يكون تناغم بين املك اصل واملك سيولة». S = the nearest STRONG support zone below the price, R = the nearest STRONG
# resistance zone above. FORECAST = DOWN (to S.top) if it is nearer in ATR(H1) than R.bottom, else UP; |dS − dR| < 0.25
# ATR: the daily market decides (DOWN market → DOWN). Both modes get the same forecast and the same level:
#   DOWN — cash WAIT_DIP «⏳ انتظر، اشترِ عند S.top» · holder SELL_REBUY «⬇ متوقع نزول إلى S.top» (sell_at = price)
#   UP   — cash BUY_NOW  «اشترِ الآن، متوقع صعود إلى R.bottom» · holder HOLD_SELL_ABOVE «بِع عند R.bottom»
# level = the forecast level, other = the opposite level (the forecast is wrong if it comes first); reach = the 24 h
# touch model of the level (chances.touch_live, when the asset has one); bounce = the tested share of TESTED.
# finished(): TARGET = level touched, STOP = other touched. No strong level at all = WAIT / HOLD_SELL_ABOVE empty.
VIEW_RULE = "VIEW-1.1"
# research/one_view_gap (2024-12 → 2026-12, minimum gap): the forecast level touched within 24 h, % — used when the asset
# has no validated 24 h touch model (BTC, SOL, XRP, BNB, DOGE)
VIEW_REACH = {"DOWN": {"XAU": 56.2, "BTC": 62.5, "ETH": 68.7, "SOL": 72.4, "*": 66.0},
              "UP": {"XAU": 62.9, "BTC": 61.4, "ETH": 66.5, "SOL": 70.0, "*": 65.4}}


# ADDENDUM 2026-12-09 (owner «نعم», research/one_view_days): WEEK and MONTH get the same single forecast from their own
# daily levels (outlook.horizon_levels: one timeframe, so STRONG = tests ≥ 3), ATR = the WEEK / MONTH one (ATR(H1)·√24),
# and are recorded like HOURS (on change and after each finish). reach / bounce = the tested shares below (all four
# assets, 2024-12 → 2026-12, research/one_view_gap with the minimum gap: level touched in 7 / 30 days; bounce = back 1 / 2 daily ATR before a 0.5 ATR break).
DAYS_TESTED = {"WEEK": {"DOWN": (48.1, 51.4), "UP": (52.4, 50.9)}, "MONTH": {"DOWN": (62.2, 30.1), "UP": (69.3, 37.6)}}


# 1.2 tables. HOURS supports: research/support_strength (2024-12 → 2026-12); HOURS resistances: research/level_strength
# A; WEEK / MONTH: research/level_strength B (a cell with fewer than 100 cases falls back to DAYS_TESTED).
def level_strength(z: dict, days: bool = False) -> str:
    t = int(z.get("tests") or 0)
    n = len(z.get("timeframes") or z.get("tfs") or [])
    if days:   # daily levels carry one timeframe
        return "STRONG" if t >= 3 else ("MEDIUM" if t == 2 else "WEAK")
    if t >= 3 and n >= 2:
        return "STRONG"
    if (t >= 3 and n == 1) or (t == 2 and n >= 2):
        return "MEDIUM"
    return "WEAK"


HOURS_STRENGTH = {
    "DOWN": {"STRONG": {"reach": 63.7, "bounce": {"XAU": 53.2, "BTC": 51.3, "ETH": 60.5, "SOL": 64.0, "*": 58.2}},
             "MEDIUM": {"reach": 63.5, "bounce": {"XAU": 42.6, "BTC": 41.7, "ETH": 51.9, "SOL": 45.9, "*": 46.2}},
             "WEAK": {"reach": 61.4, "bounce": {"XAU": 31.3, "BTC": 28.6, "ETH": 45.1, "SOL": 45.5, "*": 37.7}}},
    "UP": {"STRONG": {"reach": 62.9, "bounce": {"XAU": 53.2, "BTC": 55.6, "ETH": 61.3, "SOL": 63.8, "*": 59.5}},
           "MEDIUM": {"reach": 64.1, "bounce": {"XAU": 45.6, "BTC": 32.8, "ETH": 51.2, "SOL": 54.2, "*": 45.5}},
           "WEAK": {"reach": 65.6, "bounce": {"XAU": 23.7, "BTC": 40.6, "ETH": 43.3, "SOL": 42.7, "*": 36.7}}},
}
DAYS_STRENGTH = {"WEEK": {"DOWN": {"STRONG": (53.4, 52.3), "MEDIUM": (49.5, 43.9), "WEAK": (46.8, 36.8)},
                          "UP": {"STRONG": (57.6, 48.0), "MEDIUM": (44.0, 47.8), "WEAK": (58.7, 44.7)}},
                 "MONTH": {"DOWN": {"STRONG": (69.4, 30.8), "MEDIUM": (38.3, 62.7)},
                           "UP": {"STRONG": (72.1, 37.8), "WEAK": (51.8, 31.6)}}}


# grades-0.1 (owner 2026-12-11 «نعم»; research/grades + its confirmation on XRP / BNB / DOGE, assets never studied):
# GRADE A = the other level is ≥ 2× farther than the forecast's level («clear»), every frame. pct = all the tested
# samples together (XAU BTC ETH SOL dev + holdout, XRP BNB DOGE): HOURS 71 %, WEEK 79 %, MONTH 74 %.
# GRADE C = WEEK, not clear AND the level not STRONG: 51 % (52 / 49 %).
GRADES = {"A": {"HOURS": 71, "WEEK": 79, "MONTH": 74}, "C": {"WEEK": 51}}


def grade(horizon: str, dS: float, dR: float, fc: str, st: str, vol_calm: Optional[bool] = None) -> dict:
    near, far = (dS, dR) if fc == "DOWN" else (dR, dS)
    clear = near > 0 and far >= 2 * near
    if clear:
        return {"grade": "A", "grade_pct": GRADES["A"][horizon]}
    if horizon == "WEEK" and st != "STRONG":
        return {"grade": "C", "grade_pct": GRADES["C"]["WEEK"]}
    return {"grade": None, "grade_pct": None}


def view_plan(a: str, holder: bool, price: float, sup_z: Optional[list], res_z: Optional[list], atr: Optional[float],
              m: Optional[dict], bars: Optional[list] = None, touch=None, horizon: str = "HOURS",
              vol_calm: Optional[bool] = None) -> dict:
    mk = {"rule": VIEW_RULE, "market": None if not m else ("UP" if m.get("up") else "DOWN"),
          "up_level": (m or {}).get("ma50"), "position": None}
    gold = a == "XAU"
    empty = {"kind": "HOLD_SELL_ABOVE" if holder else "WAIT", "buy_at": None, "sell_at": None, "invalid": None, **mk}
    if not atr:
        return empty
    days = horizon != "HOURS"
    # 1.2 (owner 2026-12-09 «لا اشترط ان يكون الدعم قويا ... احسب قوة الدعم ونسبة ارتداد السعر منه»): EVERY level, the
    # nearest one beyond the gap, with its strength (level_strength) and that strength's tested reach / bounce.
    strong = lambda zs: [z for z in zs or [] if z.get("zone_high") is not None and z.get("zone_low") is not None]  # noqa: E731
    # owner 2026-12-09 («الفارق 5 دولار فقط»): a level nearer than the minimum gap is not a forecast — HOURS: 15 USD
    # gold / 0.65 % crypto (the app's gap); WEEK / MONTH: half their ATR. The next level beyond it is used.
    gap = (0.5 * atr) if days else (15.0 if gold else price * 0.0065)
    ss = sorted((z for z in strong(sup_z) if float(z["zone_high"]) <= price - gap), key=lambda z: -float(z["zone_high"]))
    rr = sorted((z for z in strong(res_z) if float(z["zone_low"]) >= price + gap), key=lambda z: float(z["zone_low"]))
    S, R = (ss[0] if ss else None), (rr[0] if rr else None)
    if not S and not R:
        return empty
    # owner 2026-12-11 («لا يوجد دعم فرجح الصعود؟؟»): with only one side the forecast was «the side that exists» —
    # never tested (every study required both levels) and no evidence of a direction. No forecast: the app says the
    # price is at its lows (no support under it) / highs in this frame.
    if not S or not R:
        return {**empty, "edge": "LOW" if not S else "HIGH"}
    dS = (price - float(S["zone_high"])) / atr if S else 1e9
    dR = (float(R["zone_low"]) - price) / atr if R else 1e9
    if S and R and abs(dS - dR) < 0.25:
        fc = "DOWN" if mk["market"] == "DOWN" else "UP"
    else:
        fc = "DOWN" if dS < dR else "UP"
    if fc == "DOWN":
        lv, other, z = float(S["zone_high"]), (float(R["zone_low"]) if R else None), S
        if holder:
            i = {"kind": "SELL_REBUY", "sell_at": round(float(price), 6), "buy_at": round(lv, 6),
                 "invalid": other if other is not None else round(2 * price - lv, 6)}
        else:
            i = {"kind": "WAIT_DIP", "buy_at": round(lv, 6), "sell_at": round(lv + 15.0 if gold else lv * 1.0065, 6),
                 "invalid": round(float(S["zone_low"]) - 0.5 * atr, 6)}
    else:
        lv, other, z = float(R["zone_low"]), (float(S["zone_high"]) if S else None), R
        # audit 2026-12-10: no support under the price (at lows) — the cash idea is WAIT, not «اشترِ الآن»
        i = {"kind": "HOLD_SELL_ABOVE" if holder else ("BUY_NOW" if S else "WAIT"),
             "buy_at": None if (holder or not S) else round(float(price), 6),
             "sell_at": round(lv, 6), "invalid": other if other is not None else round(2 * price - lv, 6)}
    st = level_strength(z, days)
    # owner 2026-12-23 (mockup «نعم»): the whole zone, display only — the level stays its first-touch edge (zone_high to
    # buy, zone_low to sell), which is already the entry «صفقاتنا» records; no rule changes
    i = {**i, "zone_low": round(float(z["zone_low"]), 6), "zone_high": round(float(z["zone_high"]), 6)}
    reach = None
    if days:
        r_, b_ = DAYS_STRENGTH[horizon][fc].get(st) or DAYS_TESTED[horizon][fc]
        return {**i, **grade(horizon, dS, dR, fc, st, vol_calm), "forecast": fc, "level": round(lv, 6), "other": None if other is None else round(other, 6),
                "reach": round(r_ / 100, 3), "bounce": b_, "tested": b_, "level_tests": int(z.get("tests") or 0),
                "strength": st, "side": "BUY" if fc == "DOWN" else "SELL", **mk}
    tb = HOURS_STRENGTH[fc][st]
    bounce = tb["bounce"].get(a, tb["bounce"]["*"])
    try:
        import chances
        tm = (chances.model("touch_models.json") if bars else None) if touch is None else touch
        mdl = ((((tm or {}).get("assets") or {}).get(a) or {}).get("24") or {})
        if mdl.get("model") and bars:
            r = chances.touch_live(mdl["model"], bars, lv, float(price))
            reach = round(float(r), 3) if r is not None else None
    except Exception:  # noqa: BLE001 — no live reach: the tested one below
        reach = None
    if reach is None:
        reach = round(tb["reach"] / 100, 3)
    return {**i, **grade(horizon, dS, dR, fc, st), "forecast": fc, "level": round(lv, 6),
            "other": None if other is None else round(other, 6), "reach": reach, "bounce": bounce, "tested": bounce, "level_tests": int(z.get("tests") or 0),
            "strength": st, "side": "BUY" if fc == "DOWN" else "SELL", **mk}


def record(snaps: dict, repo: Path, now: datetime, lines: list) -> int:
    """Record new IDEAs from {asset: snapshot}. Returns how many were added."""
    try:
        import market as MK
        mstate = MK.load_state(repo)
    except Exception:  # noqa: BLE001
        mstate = {}
    p = repo / FILE
    live_h = ("HOURS", "WEEK", "MONTH") if mstate else ("HOURS",)   # 1.1: WEEK / MONTH follow the forecast too
    open_keys = {(e["data"]["asset"], e["data"]["horizon"], e["data"]["mode"]) for e in lines
                 if e["kind"] == "IDEA" and _ts(e["data"]["expires"]) > now and e["data"]["horizon"] not in live_h}
    last_h = {}
    for e in lines:
        if e["kind"] == "IDEA" and e["data"].get("horizon") in live_h:
            last_h[(e["data"]["asset"], e["data"]["mode"]) if e["data"]["horizon"] == "HOURS"
                   else (e["data"]["asset"], e["data"]["horizon"], e["data"]["mode"])] = e
    added = 0
    btc_trends = {o.get("horizon"): o.get("trend") for o in (snaps.get("BTC") or {}).get("outlooks") or []}
    SKIPPED.clear()
    for a in ASSETS:
        s = snaps.get(a)
        if not s or s.get("price") is None or s.get("market_closed") or s.get("mode", "LIVE") != "LIVE":
            SKIPPED[a] = ("no snapshot" if not s else "no price" if s.get("price") is None else
                          "market closed" if s.get("market_closed") else f"mode {s.get('mode')}")
            continue
        # owner 2026-12-10 («لا يوجد مستوى قريب» while the levels are on screen): the server's data-quality gate blocks
        # the analysis (no levels in the snapshot) — that is not «no level»; nothing is recorded and the app says why
        if s.get("health") == "FAIL" or s.get("action") == "UNAVAILABLE":
            SKIPPED[a] = "data paused: " + ",".join(s.get("health_fail") or []) if s.get("health") == "FAIL" else "data paused"
            continue
        try:
            if not timedelta(0) <= now - _ts(s["as_of"]) <= STALE:
                SKIPPED[a] = f"stale as_of {s.get('as_of')}"
                continue
        except (KeyError, ValueError):
            SKIPPED[a] = "no as_of"
            continue
        for o in s.get("outlooks") or []:
            h = o.get("horizon")
            if h not in HORIZONS or "trend" not in o:
                continue
            for mode in ("cash", "holder"):
                if (a, h, mode) in open_keys:
                    continue
                sup = [float(x) for x in o.get("supports") or []]
                res = [float(x) for x in o.get("resistances") or []]
                atr = s.get("atr_h1")
                atr = float(atr) if isinstance(atr, (int, float)) and atr > 0 else None
                btc_trend = btc_trends.get(h) if a in FOLLOWS_BTC else None
                bp = s.get("buy_pressure_4h") if h == "HOURS" else None
                bp = float(bp) if isinstance(bp, (int, float)) else None
                zones = o.get("support_zones") if h == "HOURS" else None
                atr_h = atr if h == "HOURS" or atr is None else atr * DAY_K
                hk = (a, mode) if h == "HOURS" else (a, h, mode)
                if h != "HOURS" and mstate:
                    i = view_plan(a, mode == "holder", float(s["price"]), o.get("support_zones"),
                                  o.get("resistance_zones"), atr_h, mstate.get(a), horizon=h, vol_calm=o.get("vol_calm"))
                elif h == "HOURS" and mstate:   # no market file at all (old repos, tests): the 0.8 rule
                    try:
                        f = repo / BARS[a]
                        hbars = json.loads(f.read_text()) if f.exists() else None
                    except Exception:  # noqa: BLE001
                        hbars = None
                    i = view_plan(a, mode == "holder", float(s["price"]), o.get("support_zones"),
                                  o.get("resistance_zones"), atr_h, mstate.get(a), hbars)
                else:
                    i = decide(o.get("trend"), s["price"], sup, res, mode == "holder", a, atr_h, btc_trend, bp, zones)
                why_new, prev = None, None
                if h in live_h:
                    prev = last_h.get(hk)
                    # owner 2026-12-11 «نعم» (hysteresis-0.1 finding): WEEK / MONTH were tested ONCE A DAY at the daily
                    # close; re-deciding them every hour flipped them 2.6× a day, an untested use. One decision per UTC
                    # day: the first run of the day decides, the later runs keep it.
                    if (h != "HOURS" and prev is not None and i.get("rule") == VIEW_RULE and prev["data"].get("rule") == VIEW_RULE
                            and _ts(prev["recorded_at"]).date() == now.date() and _ts(prev["data"]["expires"]) > now
                            and not _broken(prev["data"], float(s["price"]))):
                        continue
                    live = prev is not None and _ts(prev["data"]["expires"]) > now
                    if live:
                        pd = prev["data"]
                        end = finished(pd, _bars_since(repo, a, _ts(prev["recorded_at"])), float(s["price"]))
                        if end:
                            why_new = "FINISHED_" + end
                        elif changed(pd, i, atr_h if h != "HOURS" else atr):
                            why_new = "CHANGED"
                        else:
                            continue
                if i["kind"] == "NONE":
                    continue
                if h == "HOURS" and mode == "cash" and "support_price" in i and i.get("rule") not in (TREND_RULE, SIGNAL_RULE, VIEW_RULE):
                    try:
                        import chances
                        f = repo / BARS[a]
                        bars = json.loads(f.read_text()) if f.exists() else None
                        i.update(chances.tested(a, i, float(s["price"]), atr, bars))
                    except Exception:  # noqa: BLE001 — the 0.6 numbers stay
                        pass
                extra = {"atr_h1": atr, "atr_used": atr_h, "btc_trend": btc_trend, "buy_pressure_4h": bp}
                if i.get("note") in ("BTC_DOWN", "SELLERS") and i.get("rule") not in (TREND_RULE, SIGNAL_RULE, VIEW_RULE):
                    sh = decide(o.get("trend"), s["price"], sup, res, mode == "holder", a, atr_h, None, None, zones)
                    extra["shadow"] = {k: sh[k] for k in ("kind", "buy_at", "sell_at", "invalid")}
                if why_new:
                    extra["replaces"] = prev["seq"]
                    extra["why_new"] = why_new
                data = {"version": VERSION, "asset": a, "horizon": h, "mode": mode, "price": float(s["price"]),
                        "trend": o.get("trend"), "supports": sup, "resistances": res, **i, **extra,
                        "source_as_of": s["as_of"], "expires": (now + timedelta(hours=HORIZONS[h])).strftime("%Y-%m-%dT%H:%M:%SZ")}
                _append(p, lines, "IDEA", data, now)
                open_keys.add((a, h, mode))
                if h in live_h:
                    last_h[hk] = lines[-1]
                added += 1
    return added


def write_plans(repo: Path, now: datetime, lines: list) -> dict:
    """studies/current_plans.json: the active HOURS plan per asset and mode, as the app shows it."""
    last = {}
    for e in lines:
        if e["kind"] == "IDEA" and e["data"].get("horizon") == "HOURS":
            last[(e["data"]["asset"], e["data"]["mode"])] = e
        elif e["kind"] == "IDEA" and e["data"].get("rule") == VIEW_RULE:   # 1.1: «WEEK|cash», «MONTH|holder», …
            last[(e["data"]["asset"], e["data"]["horizon"] + "|" + e["data"]["mode"])] = e
    out = {"version": VERSION, "at": now.strftime("%Y-%m-%dT%H:%M:%SZ"), "plans": {},
           # 2026-12-10: any asset the server gave no usable analysis this run (not a closed market) — the app then
           # computes the forecast itself instead of showing an old empty plan
           "paused": {a: r for a, r in SKIPPED.items() if not r.startswith(("market closed", "mode "))}}
    for (a, mode), e in sorted(last.items()):
        d = e["data"]
        if _ts(d["expires"]) <= now:
            continue
        end = finished(d, _bars_since(repo, a, _ts(e["recorded_at"])), None)
        out["plans"].setdefault(a, {})[mode] = {
            "seq": e["seq"], "at": e["recorded_at"], "kind": d["kind"], "price": d.get("price"),
            "buy_at": d.get("buy_at"), "sell_at": d.get("sell_at"), "invalid": d.get("invalid"),
            "expires": d["expires"], "finished": end, "rule": d.get("rule"), "market": d.get("market"),
            "up_level": d.get("up_level"), "buy2_at": d.get("buy2_at"), "tested": d.get("tested"), "side": d.get("side"),
            "forecast": d.get("forecast"), "level": d.get("level"), "other": d.get("other"), "reach": d.get("reach"),
            "bounce": d.get("bounce"), "strength": d.get("strength"), "edge": d.get("edge"),
            "grade": d.get("grade"), "grade_pct": d.get("grade_pct"),
            "zone_low": d.get("zone_low"), "zone_high": d.get("zone_high")}
    try:   # owner 2026-12-29 («نعم»): the buy level once said stays — display only, see kept.py
        import kept
        load = lambda x: json.loads((repo / BARS[x]).read_text()) if (repo / BARS[x]).exists() else []  # noqa: E731
        out["kept"] = kept.build(lines, load, now)
        out["zones"] = kept.zones(lines, load, now)     # owner 2026-12-30 («نعم»): one buy and one sell zone for everybody
    except Exception:  # noqa: BLE001 — never holds the record back
        pass
    (repo / PLANS).write_text(json.dumps(out, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    return out


def settle(repo: Path, now: datetime, lines: list) -> int:
    """Score every IDEA whose window is complete, once."""
    p = repo / FILE
    done = {e["data"]["ref"] for e in lines if e["kind"] == "IDEA_RESULT"}
    n = 0
    for e in list(lines):
        if e["kind"] != "IDEA" or e["seq"] in done:
            continue
        d = e["data"]
        rec, exp = _ts(e["recorded_at"]), _ts(d["expires"])
        f = repo / BARS[d["asset"]]
        if now < exp + timedelta(hours=1) or not f.exists():
            continue
        bars = [b for b in json.loads(f.read_text()) if rec <= _ts(b[0]) and _ts(b[0]) + timedelta(hours=1) <= exp]
        r = score(d, bars)
        res = {"ref": e["seq"], "asset": d["asset"], "horizon": d["horizon"], "mode": d["mode"],
               "kind": d["kind"], "bars": len(bars), "outcome": "SCORED" if r else "NO_DATA", "result": r,
               "version": d.get("version", "beginner-ideas-0.1")}
        if d.get("shadow"):
            res["shadow_result"] = score(dict(d, **d["shadow"]), bars)
            res["shadow_kind"] = d["shadow"]["kind"]
        _append(p, lines, "IDEA_RESULT", res, now)
        n += 1
    return n


def _by_kind(rows: list) -> dict:
    kinds = sorted({r["kind"] for r in rows})
    return {"by_kind": {k: verdict([r for r in rows if r["kind"] == k]) for k in kinds},
            "by_kind_horizon": {f"{k}|{h}": verdict([r for r in rows if r["kind"] == k and r["horizon"] == h])
                                for k in kinds for h in HORIZONS if any(r["kind"] == k and r["horizon"] == h for r in rows)}}


def stats(lines: list) -> dict:
    ver = {e["seq"]: e["data"].get("version", "beginner-ideas-0.1") for e in lines if e["kind"] == "IDEA"}
    res = [e["data"] for e in lines if e["kind"] == "IDEA_RESULT" and e["data"]["outcome"] == "SCORED"]
    rows = [dict(x["result"], kind=x["kind"], horizon=x["horizon"], asset=x.get("asset"),
                 version=ver.get(x["ref"], "beginner-ideas-0.1"))
            for x in res]
    cur = [r for r in rows if r["version"] == VERSION]
    out = {"version": VERSION, "ideas": sum(1 for e in lines if e["kind"] == "IDEA"), "scored": len(rows),
           "scored_current_version": len(cur), **_by_kind(cur),
           "by_version": {v: dict(scored=sum(1 for r in rows if r["version"] == v), **_by_kind([r for r in rows if r["version"] == v]))
                          for v in sorted({r["version"] for r in rows})}}
    out["by_asset"] = {a: dict(scored=sum(1 for r in cur if r["asset"] == a), **_by_kind([r for r in cur if r["asset"] == a]))
                       for a in ASSETS if any(r["asset"] == a for r in cur)}
    sr = [r for r in cur if r["kind"] == "SELL_REBUY"]
    if sr:
        out["sell_rebuy_rose_no_return"] = round(sum(1 for r in sr if r.get("rose_no_return")) / len(sr), 3)
    note = {e["seq"]: e["data"].get("note") for e in lines if e["kind"] == "IDEA"}
    for name, nt in (("btc_filter", "BTC_DOWN"), ("buyers_filter", "SELLERS")):
        pairs = [(x["result"], x["shadow_result"]) for x in res if x.get("shadow_result") and note.get(x["ref"]) == nt]
        if pairs:
            n = len(pairs)
            out[name] = {"n": n, "shown_mean_edge_pct": round(sum(a["edge_pct"] for a, _ in pairs) / n, 3),
                         "shadow_mean_edge_pct": round(sum(b["edge_pct"] for _, b in pairs) / n, 3),
                         "filter_better_share": round(sum(1 for a, b in pairs if a["idea_pct"] > b["idea_pct"]) / n, 3),
                         "verdict": "INSUFFICIENT" if n < MIN_N else ("HELPS" if sum(a["idea_pct"] - b["idea_pct"]
                                                                      for a, b in pairs) > 0 else "DOES_NOT_HELP")}
    # 0.5: were the shown chances right?  (reach: WAIT_DIP filled;  bounce: TARGET before STOP once bought)
    idea = {e["seq"]: e["data"] for e in lines if e["kind"] == "IDEA"}
    sb = {}
    for strong in (True, False):
        xs = [(idea[x["ref"]], x["result"]) for x in res if x["ref"] in idea and idea[x["ref"]].get("strong") is strong
              and x["kind"] in ("WAIT_DIP", "BUY_NOW")]
        if not xs:
            continue
        dips = [(i, r) for i, r in xs if i["kind"] == "WAIT_DIP"]
        bought = [(i, r) for i, r in xs if r.get("exit") in ("TARGET", "STOP", "END")]
        sb["strong" if strong else "weak"] = {
            "dips": len(dips),
            "reach_shown": round(sum(i["p_reach"] for i, _ in dips) / len(dips), 3) if dips else None,
            "reach_happened": round(sum(1 for _, r in dips if r.get("exit") != "NOT_FILLED") / len(dips), 3) if dips else None,
            "bought": len(bought),
            "bounce_shown": round(sum(i["p_bounce"] for i, _ in bought) / len(bought), 3) if bought else None,
            "bounce_happened": round(sum(1 for _, r in bought if r.get("exit") == "TARGET") / len(bought), 3) if bought else None,
            "broke": round(sum(1 for _, r in bought if r.get("exit") == "STOP") / len(bought), 3) if bought else None}
    if sb:
        out["support_buy"] = sb
    return out


def apply(inp: str, repo: str = ".", now: Optional[datetime] = None) -> dict:
    now = now or datetime.now(timezone.utc)
    repo_p = Path(repo)
    lines = _load(repo_p / FILE)
    snaps = {}
    for a in ASSETS:
        f = Path(inp) / f"snap_{a}.json"
        if f.exists():
            try:
                snaps[a] = json.loads(f.read_text())
            except ValueError:
                pass
    keep_bars(snaps, repo_p)
    added = record(snaps, repo_p, now, lines)
    try:
        write_plans(repo_p, now, lines)
    except Exception:  # noqa: BLE001 — the record itself never depends on this file
        pass
    scored = settle(repo_p, now, lines)
    st = stats(lines)
    st["last_run"] = {"at": now.strftime("%Y-%m-%dT%H:%M:%SZ"), "added": added, "scored": scored, "skipped": dict(SKIPPED),
                      "trend_in_snapshot": any("trend" in o for s in snaps.values() for o in s.get("outlooks") or [])}
    (repo_p / "studies").mkdir(exist_ok=True)
    (repo_p / "studies" / "beginner_ideas_stats.json").write_text(json.dumps(st, indent=1, ensure_ascii=False) + "\n")
    return st


if __name__ == "__main__":
    import sys
    try:
        r = apply(sys.argv[1] if len(sys.argv) > 1 else ".", sys.argv[2] if len(sys.argv) > 2 else ".")
        print("beginner ideas:", r["last_run"])
    except Exception as e:  # noqa: BLE001  (never blocks the range ledger)
        print("beginner ideas failed:", e)
