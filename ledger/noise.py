"""Noise filter for the record (record-1.3, owner 2026-12-24 «2»): a «اشترِ الآن» / «بِع الآن» is recorded only when the
app SHOWS it. The app (android Noise.kt + ViewCard) hides a direction when:
  · the forecast is against the ~2-day trend (EMA 48 of the H1 closes and its 6-hour slope) and is not confirmed;
  · the price sits in the middle between the forecast's two levels — 45–55 %, or 40–60 % in a choppy market
    (two of: Choppiness(14) > 61, ADX(14) < 20, Efficiency Ratio(14) < 0.30) — and is not confirmed.
Confirmed = two hourly closes beyond the last swing (low / high of the 12 bars before them), or a real move (the last
3 hours ≥ 2 × the mean hourly move × √3, its way). Same numbers as the app; the bars are the closed H1 bars up to the
idea's hour."""
from __future__ import annotations

from math import log10, sqrt

HIST: dict = {}      # asset -> closed H1 bars [[iso, o, h, l, c], ...]


def evaluate(bars: list):
    n = len(bars)
    if n < 30:
        return None
    h = [float(b[2]) for b in bars]; l = [float(b[3]) for b in bars]; cl = [float(b[4]) for b in bars]
    p = 14
    tr = [max(h[i] - l[i], abs(h[i] - cl[i - 1]), abs(l[i] - cl[i - 1])) for i in range(1, n)]
    trs = sum(tr[-p:]); span = max(h[-p:]) - min(l[-p:])
    chop = 100 * log10(trs / span) / log10(p) if span > 0 and trs > 0 else None
    pdm = [max(h[i] - h[i - 1], 0) if (h[i] - h[i - 1]) > (l[i - 1] - l[i]) else 0.0 for i in range(1, n)]
    mdm = [max(l[i - 1] - l[i], 0) if (l[i - 1] - l[i]) > (h[i] - h[i - 1]) else 0.0 for i in range(1, n)]
    atr, sp, sm = sum(tr[:p]), sum(pdm[:p]), sum(mdm[:p])
    dx = []
    for i in range(p, len(tr)):
        atr = atr - atr / p + tr[i]; sp = sp - sp / p + pdm[i]; sm = sm - sm / p + mdm[i]
        pdi = 100 * sp / atr if atr > 0 else 0.0; mdi = 100 * sm / atr if atr > 0 else 0.0
        dx.append(100 * abs(pdi - mdi) / (pdi + mdi) if pdi + mdi > 0 else 0.0)
    adx = None
    if len(dx) >= p:
        adx = sum(dx[:p]) / p
        for v in dx[p:]:
            adx = (adx * (p - 1) + v) / p
    w = cl[-(p + 1):]
    path = sum(abs(w[i] - w[i - 1]) for i in range(1, len(w)))
    er = abs(w[-1] - w[0]) / path if path > 0 else None
    votes = sum([chop is not None and chop > 61, adx is not None and adx < 20, er is not None and er < 0.30])
    k = 2.0 / 49
    e = sum(cl[:48]) / 48; ema = []
    for i in range(48, n):
        e = cl[i] * k + e * (1 - k); ema.append(e)
    higher = None
    if len(ema) >= 7:
        if cl[-1] > ema[-1] and ema[-1] > ema[-7]:
            higher = "UP"
        elif cl[-1] < ema[-1] and ema[-1] < ema[-7]:
            higher = "DOWN"
    lo_sw = min(l[n - 14:n - 2]); hi_sw = max(h[n - 14:n - 2])
    c_up = cl[-1] > hi_sw and cl[-2] > hi_sw
    c_dn = cl[-1] < lo_sw and cl[-2] < lo_sw
    ww = cl[-25:]
    noise = sum(abs(ww[i] / ww[i - 1] - 1) for i in range(1, len(ww))) / (len(ww) - 1)
    z = (cl[-1] / cl[-4] - 1) / (noise * sqrt(3)) if noise > 0 else None
    return {"chop": chop, "adx": adx, "er": er, "range": votes >= 2, "higher": higher, "up": c_up, "down": c_dn, "z": z}


def allows(asset: str, bar_time: str, idea: dict) -> bool:
    """Would the app show this «now» idea's direction? Missing data → yes (as before)."""
    fc, lv, ot, px = idea.get("forecast"), idea.get("level"), idea.get("other"), idea.get("price")
    if fc not in ("UP", "DOWN") or lv is None or ot is None or px is None:
        return True
    bars = [b for b in HIST.get(asset) or [] if b[0] <= bar_time][-120:]
    nz = evaluate(bars)
    down = fc == "DOWN"
    lo, hi = (float(lv), float(ot)) if down else (float(ot), float(lv))
    pos = (float(px) - lo) / (hi - lo) if hi > lo else 0.0
    if nz is None:
        return not (0.45 <= pos <= 0.55)
    real = nz["z"] is not None and abs(nz["z"]) >= 2 and (nz["z"] > 0) == (not down)
    confirmed = real or (nz["down"] if down else nz["up"])
    against = nz["higher"] is not None and ((down and nz["higher"] == "UP") or (not down and nz["higher"] == "DOWN"))
    if against and not confirmed:
        return False
    a, b = (0.40, 0.60) if nz["range"] else (0.45, 0.55)
    return not (a <= pos <= b and not confirmed)
