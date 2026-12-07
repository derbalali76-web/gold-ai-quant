"""Tested chances for «اشترِ عند الدعم» (beginner-ideas-0.7, owner 2026-12-07). Pure standard library.

The support picked by at_support() is unchanged; only the three numbers shown with it are replaced when tested
evidence exists for the asset (otherwise the 0.5 numbers stay, marked with their source):
  p_reach   reach-0.1 curve        -> touch-24h: the validated touch model of the app (models/touch_models.json,
                                       backend/goldquant/touch.py `live`, horizon 24 h, qualified only) for the price
                                       reaching the support zone top (the buy price) within 24 h.
  p_bounce  support-0.1 constants  -> outcome3: the pre-registered next-day table (models/scenario_history.json,
  p_break                              outcome3-0.1.0): with the stop `a` ATR(H1) below the entry and the target `b` ATR
                                       above it, P(target first) / P(stop first) — usable cell only (nearest grid point
                                       within 0.25 ATR), the same reading as the app's scenario card.
A copy runs on the phone (TestedChances.kt); a test checks this file against touch.py.
"""
from __future__ import annotations

import json
import math
import urllib.request
from datetime import datetime, timedelta, timezone

MODELS = "https://raw.githubusercontent.com/derbalali76-web/gold-ai-quant/main/models/"
GRID = [0.5 * i for i in range(1, 13)]
_CACHE: dict = {}


def model(name: str):
    if name not in _CACHE:
        try:
            with urllib.request.urlopen(MODELS + name, timeout=20) as r:
                _CACHE[name] = json.loads(r.read().decode("utf-8"))
        except Exception:  # noqa: BLE001 — no model: the 0.5 numbers stay
            _CACHE[name] = None
    return _CACHE[name]


def _interp(x: float, xp: list, fp: list) -> float:
    if x <= xp[0]:
        return fp[0]
    if x >= xp[-1]:
        return fp[-1]
    i = 1
    while xp[i] < x:
        i += 1
    if xp[i] == xp[i - 1]:
        return fp[i]
    return fp[i - 1] + (x - xp[i - 1]) * (fp[i] - fp[i - 1]) / (xp[i] - xp[i - 1])


def _features(bars: list) -> dict | None:
    """touch.origin_features(...).iloc[-1] for hourly bars [[iso_open, o, h, l, c], ...] (oldest first)."""
    n = len(bars)
    if n < 15:
        return None
    hi = [float(b[2]) for b in bars]
    lo = [float(b[3]) for b in bars]
    c = [float(b[4]) for b in bars]
    tr = [max(hi[i] - lo[i], abs(hi[i] - (c[0] if i == 0 else c[i - 1])), abs(lo[i] - (c[0] if i == 0 else c[i - 1])))
          for i in range(n)]
    atr = [float("nan") if i < 13 else sum(tr[i - 13:i + 1]) / 14 for i in range(n)]
    a = atr[-1]
    f = {"atr": a, "r24": (c[-1] - c[-25]) / a if n > 24 else float("nan"),
         "r120": (c[-1] - c[-121]) / a if n > 120 else float("nan")}
    r = [float("nan")] + [math.log(c[i]) - math.log(c[i - 1]) for i in range(1, n)]
    for w, k in ((4, "rv4"), (24, "rv24"), (168, "rv168")):
        xs = [x for x in r[max(0, n - w):] if not math.isnan(x)]
        if len(xs) < max(2, w // 2):
            f[k] = float("nan")
        else:
            m = sum(xs) / len(xs)
            sd = math.sqrt(sum((x - m) ** 2 for x in xs) / (len(xs) - 1))
            f[k] = math.log(sd * c[-1] / a + 1e-6)
    lat = [math.log(atr[i] / c[i]) if not math.isnan(atr[i]) else float("nan") for i in range(n)]
    win = sorted(x for x in lat[max(0, n - 720):] if not math.isnan(x))
    if len(win) < 240:
        f["atrz"] = float("nan")
    else:
        k = len(win)
        med = win[k // 2] if k % 2 else (win[k // 2 - 1] + win[k // 2]) / 2
        f["atrz"] = lat[-1] - med
    t = datetime.fromisoformat(str(bars[-1][0]).replace("Z", "+00:00")).astimezone(timezone.utc) + timedelta(hours=1)
    how = t.weekday() * 24 + t.hour
    f["hsin"], f["hcos"], f["wkend"] = math.sin(2 * math.pi * how / 168), math.cos(2 * math.pi * how / 168), float(t.weekday() >= 5)
    return f


def touch_live(params: dict, bars: list, price: float, now_price: float) -> float | None:
    """touch.live(...)['probability'] (None when not computable or out of range)."""
    if len(bars) < 300 or not now_price or now_price <= 0 or price == now_price:
        return None
    f = _features(bars)
    if f is None or not f["atr"] > 0:
        return None
    side = 1.0 if price > now_price else -1.0
    d_true = abs(price - now_price) / f["atr"]
    lo, hi = params["dist_range"]
    if d_true > hi * 3:
        return None
    d = min(max(d_true, lo), hi)
    row = {"ld": math.log(d), "ld2": math.log(d) ** 2, "side": side, "s_r24": side * f["r24"], "s_r120": side * f["r120"],
           **{k: f[k] for k in ("rv4", "rv24", "rv168", "atrz", "hsin", "hcos", "wkend")}}
    x = [row.get(k, float("nan")) for k in params["features"]]
    if any(not math.isfinite(v) for v in x):
        return None
    z = params["intercept"] + sum((x[i] - params["mean"][i]) / params["scale"][i] * params["coef"][i] for i in range(len(x)))
    p = _interp(1 / (1 + math.exp(-z)), params["iso_x"], params["iso_y"])
    return round(p, 3)


def outcome_cell(table: dict | None, a: float, b: float):
    """(p_down, p_up, p_none) of the usable outcome3 cell nearest to (a, b) within 0.25 ATR, else None."""
    if not table or not (a > 0 and b > 0):
        return None
    ga, gb = min(GRID, key=lambda g: abs(g - a)), min(GRID, key=lambda g: abs(g - b))
    if abs(ga - a) > 0.25 or abs(gb - b) > 0.25:
        return None
    c = ((table.get("outcome3") or {}).get("cells") or {}).get(f"{ga}|{gb}")
    if not c or not c[8]:
        return None
    return c[0], c[1], c[2]


def tested(asset: str, idea: dict, price: float, atr: float | None, bars: list | None,
           touch_models=None, history=None) -> dict:
    """The 0.7 numbers for a cash HOURS idea of at_support (keys p_reach / p_bounce / p_break / chance_src)."""
    out = {"chance_src": {"reach": "reach-0.1", "bounce": "support-0.1"}}
    if "support_price" not in idea or not atr or atr <= 0:
        return out
    touch_models = model("touch_models.json") if touch_models is None else touch_models
    history = model("scenario_history.json") if history is None else history
    entry = float(idea["buy_at"]) if idea.get("kind") != "BUY_NOW" else float(price)
    if idea.get("kind") in ("WAIT_DIP", "WAIT") and entry < price and bars:
        m = ((((touch_models or {}).get("assets") or {}).get(asset) or {}).get("24") or {})
        if (m.get("report") or {}).get("qualified") and m.get("model"):
            pr = touch_live(m["model"], bars, entry, float(price))
            if pr is not None:
                out["p_reach"] = pr
                out["chance_src"]["reach"] = "touch-24h"
    tgt, inv = idea.get("sell_at"), idea.get("invalid")
    if tgt and inv and tgt > entry > inv:
        cell = outcome_cell(((history or {}).get("assets") or {}).get(asset), (entry - inv) / atr, (tgt - entry) / atr)
        if cell is not None:
            out["p_break"], out["p_bounce"] = cell[0], cell[1]
            out["chance_src"]["bounce"] = "outcome3"
    return out
