"""Parity fixtures for the on-phone engine (android LocalEngine.kt) — owner 2026-12-04: computation moves to the phone.

Writes android/app/src/test/resources/fixtures/engine_<case>.json: the input bars (M15 / M30 / H1 / H4, closed only)
and what the server code computes from them (levels.compute_levels without a strength model, trend.market_trend on
features.frame_features, the 4-hour buy pressure). LocalEngineParityTest must reproduce them.
usage: python tools/engine_fixtures.py [--check]   (--check: exit 1 if the committed fixtures are out of date)
"""
from __future__ import annotations

import json
import sys
from pathlib import Path

import numpy as np
import pandas as pd

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from goldquant.features import frame_features  # noqa: E402
from goldquant.levels import compute_levels  # noqa: E402
from goldquant.trend import market_trend  # noqa: E402

OUT = Path(__file__).resolve().parents[2] / "android/app/src/test/resources/fixtures"
CASES = {"sol": (68.0, 11, 0.0035), "doge": (0.18, 21, 0.003), "gold": (3650.0, 13, 0.0015)}
AS_OF = pd.Timestamp("2026-12-04 12:07", tz="UTC")
TF = {"M15": "15min", "M30": "30min", "H1": "60min", "H4": "240min"}


def market(base: float, seed: int, vol: float) -> dict:
    rng = np.random.default_rng(seed)
    n = 96 * 220  # 220 days of 15-minute bars
    idx = pd.date_range(end=AS_OF.floor("15min") - pd.Timedelta(minutes=15), periods=n, freq="15min", tz="UTC")
    drift = np.sin(np.arange(n) / 700.0) * vol * 0.15
    c = base * np.exp(np.cumsum(rng.normal(0, vol, n) + drift))
    o = np.r_[base, c[:-1]]
    hi = np.maximum(o, c) * (1 + rng.uniform(0, vol, n))
    lo = np.minimum(o, c) * (1 - rng.uniform(0, vol, n))
    v = rng.lognormal(3, 0.4, n)
    tb = v * rng.uniform(0.3, 0.7, n)
    m15 = pd.DataFrame({"open": o, "high": hi, "low": lo, "close": c, "volume": v, "taker_buy_volume": tb}, index=idx)
    agg = {"open": "first", "high": "max", "low": "min", "close": "last", "volume": "sum", "taker_buy_volume": "sum"}
    out = {}
    for tf, rule in TF.items():
        df = m15 if tf == "M15" else m15.resample(rule, origin="epoch").agg(agg).dropna()
        step = pd.Timedelta(rule)
        df = df[df.index + step <= AS_OF]          # closed bars only, as the feed serves them
        out[tf] = df.tail(1000)
    return out


def rows(df: pd.DataFrame) -> list:
    return [[int(t.timestamp()), *(float(x) for x in r)] for t, r in
            zip(df.index, df[["open", "high", "low", "close", "volume", "taker_buy_volume"]].to_numpy())]


def case(base: float, seed: int, vol: float) -> dict:
    bars = market(base, seed, vol)
    price = float(bars["M15"]["close"].iloc[-1])
    lv = compute_levels({k: bars[k] for k in ("M15", "H1", "H4")}, AS_OF.to_pydatetime(), price)
    fe = {tf: frame_features(df).iloc[-1] for tf, df in bars.items()}
    tr = market_trend(fe, "RANGE")
    h = bars["H1"].tail(4)
    bp = round(float(h["taker_buy_volume"].sum()) / float(h["volume"].sum()), 4)
    keep = ("price", "zone_low", "zone_high", "tests", "timeframes", "role_flip", "broken_recently", "distance_atr")
    return {"as_of": int(AS_OF.timestamp()), "price": price, "bars": {tf: rows(df) for tf, df in bars.items()},
            "expect": {"supports": [{k: z[k] for k in keep} for z in lv["supports"]],
                       "resistances": [{k: z[k] for k in keep} for z in lv["resistances"]],
                       "atr_h1": lv["atr_h1"], "trend": {k: tr[k] for k in ("direction", "strength", "agreement")},
                       "trend_tf": tr["per_timeframe_code"], "buy_pressure_4h": bp}}


def main(check: bool) -> int:
    stale = []
    for name, args in CASES.items():
        f = OUT / f"engine_{name}.json"
        txt = json.dumps(case(*args), separators=(",", ":")) + "\n"
        if check:
            if not f.exists() or f.read_text() != txt:
                stale.append(f.name)
        else:
            f.write_text(txt)
            print("wrote", f.name, len(txt) // 1024, "KB")
    if stale:
        print("out of date:", stale, "-> run python tools/engine_fixtures.py")
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main("--check" in sys.argv))
