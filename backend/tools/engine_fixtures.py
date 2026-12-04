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
from goldquant import outlook as OL  # noqa: E402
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


def daily_bars(base: float, seed: int, vol: float) -> pd.DataFrame:
    """1000 closed daily bars (open time 00:00 UTC), trending then turning, for the WEEK / MONTH cards."""
    rng = np.random.default_rng(seed + 100)
    n = 1000
    idx = pd.date_range(end=AS_OF.floor("D") - pd.Timedelta(days=1), periods=n, freq="D", tz="UTC")
    dv = vol * 6
    drift = np.sin(np.arange(n) / 90.0) * dv * 0.25
    c = base * np.exp(np.cumsum(rng.normal(0, dv, n) + drift - np.mean(drift)))
    o = np.r_[c[0], c[:-1]]
    hi = np.maximum(o, c) * (1 + rng.uniform(0, dv, n))
    lo = np.minimum(o, c) * (1 - rng.uniform(0, dv, n))
    v = rng.lognormal(8, 0.4, n)
    return pd.DataFrame({"open": o, "high": hi, "low": lo, "close": c, "volume": v,
                         "taker_buy_volume": v * 0.5}, index=idx)


def card(daily: pd.DataFrame, hz: str) -> dict:
    f = OL.daily_features(daily)
    price = float(f["close"].iloc[-1])
    lv = OL.horizon_levels(daily, price, hz)
    tr = OL.daily_trend_block(daily, hz)
    keep = ("price", "zone_low", "zone_high", "tests", "distance_atr")
    return {"horizon": hz, "tilt": int(OL.rule_signals(f, hz).iloc[-1]),
            "trend": {k: tr[k] for k in ("direction", "strength", "agreement")}, "trend_tf": tr["per_timeframe_code"],
            "supports": [{k: z[k] for k in keep} for z in lv["supports"]],
            "resistances": [{k: z[k] for k in keep} for z in lv["resistances"]]}


def rows(df: pd.DataFrame) -> list:
    return [[int(t.timestamp()), *(float(x) for x in r)] for t, r in
            zip(df.index, df[["open", "high", "low", "close", "volume", "taker_buy_volume"]].to_numpy())]


def frame(rows_: list, daily: bool = False) -> pd.DataFrame:
    a = np.array(rows_, dtype=float)
    idx = pd.to_datetime(a[:, 0].astype("int64"), unit="s", utc=True)
    return pd.DataFrame({"open": a[:, 1], "high": a[:, 2], "low": a[:, 3], "close": a[:, 4], "volume": a[:, 5],
                         "taker_buy_volume": a[:, 6]}, index=idx)


def expect(bars: dict, daily: pd.DataFrame, price: float) -> dict:
    """What the server code computes from these exact inputs."""
    lv = compute_levels({k: bars[k] for k in ("M15", "H1", "H4")}, AS_OF.to_pydatetime(), price)
    fe = {tf: frame_features(df).iloc[-1] for tf, df in bars.items()}
    tr = market_trend(fe, "RANGE")
    h = bars["H1"].tail(4)
    bp = round(float(h["taker_buy_volume"].sum()) / float(h["volume"].sum()), 4)
    keep = ("price", "zone_low", "zone_high", "tests", "timeframes", "role_flip", "broken_recently", "distance_atr")
    return {"expect": {"supports": [{k: z[k] for k in keep} for z in lv["supports"]],
                       "resistances": [{k: z[k] for k in keep} for z in lv["resistances"]],
                       "atr_h1": lv["atr_h1"], "trend": {k: tr[k] for k in ("direction", "strength", "agreement")},
                       "trend_tf": tr["per_timeframe_code"], "buy_pressure_4h": bp},
            "cards": [card(daily, hz) for hz in ("WEEK", "MONTH")]}


def case(base: float, seed: int, vol: float) -> dict:
    bars = market(base, seed, vol)
    price = float(bars["M15"]["close"].iloc[-1])
    daily = daily_bars(base, seed, vol)
    # round trip through the stored form, so the expectations are computed from exactly what the phone test reads
    b = {tf: rows(df) for tf, df in bars.items()}
    d = rows(daily)
    return {"as_of": int(AS_OF.timestamp()), "price": price, "bars": b, "daily": d,
            **expect({tf: frame(r) for tf, r in b.items()}, frame(d), price)}


def same(a, b, tol: float = 1e-6) -> bool:
    if isinstance(a, dict) and isinstance(b, dict):
        return a.keys() == b.keys() and all(same(a[k], b[k], tol) for k in a)
    if isinstance(a, list) and isinstance(b, list):
        return len(a) == len(b) and all(same(x, y, tol) for x, y in zip(a, b))
    if isinstance(a, float) or isinstance(b, float):
        return isinstance(a, (int, float)) and isinstance(b, (int, float)) and abs(a - b) <= tol * max(1.0, abs(a))
    return a == b


def main(check: bool) -> int:
    stale = []
    for name, args in CASES.items():
        f = OUT / f"engine_{name}.json"
        if check:
            # recompute the expectations from the COMMITTED inputs: the server code must still give the same results
            # (the random inputs themselves may differ in the last bits between numpy / pandas versions)
            if not f.exists():
                stale.append(f.name)
                continue
            old = json.loads(f.read_text())
            new = expect({tf: frame(r) for tf, r in old["bars"].items()}, frame(old["daily"]), old["price"])
            if not same({k: old.get(k) for k in ("expect", "cards")}, new):
                stale.append(f.name)
            continue
        txt = json.dumps(case(*args), separators=(",", ":")) + "\n"
        f.write_text(txt)
        print("wrote", f.name, len(txt) // 1024, "KB")
    if stale:
        print("out of date:", stale, "-> run python tools/engine_fixtures.py")
        return 1
    return 0


if __name__ == "__main__":
    sys.exit(main("--check" in sys.argv))
