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
    from goldquant.regime import classify, volatility_regime
    f15 = frame_features(bars["M15"])
    z = f15["ret_z"].iloc[-1]
    vreg = volatility_regime(classify(f15), float(z) if z == z else 0.0)
    h = bars["H1"].tail(4)
    bp = round(float(h["taker_buy_volume"].sum()) / float(h["volume"].sum()), 4)
    keep = ("price", "zone_low", "zone_high", "tests", "timeframes", "role_flip", "broken_recently", "distance_atr")
    from types import SimpleNamespace as NS
    from goldquant import checklist as CK

    def lvns(sup, res):
        mk = lambda zs, pre: [NS(name=f"{pre}{i + 1}", price=z["price"], distance_atr=z["distance_atr"]) for i, z in enumerate(zs)]
        return NS(supports=mk(sup, "S"), resistances=mk(res, "R"))
    from goldquant.px import px
    d_ns = NS(market_closed=False, vol_regime=vreg_of(bars["M15"]), quote=px(price),
              market_trend=NS(direction=tr["direction"], agreement=tr["agreement"]),
              levels=lvns(lv["supports"], lv["resistances"]))
    cks = {"HOURS": CK.build(d_ns, NS(horizon="HOURS", plan=NS(reward_risk=None, stop_loss=None), validated=False))}
    for hz in ("WEEK", "MONTH"):
        c = card(daily, hz)
        o = NS(horizon=hz, trend=NS(direction=c["trend"]["direction"], strength=c["trend"]["strength"]),
               levels=lvns(c["supports"], c["resistances"]), plan=NS(reward_risk=None, stop_loss=None), validated=False)
        cks[hz] = CK.build(d_ns, o)
    checklist = {hz: [{"code": k.code, "ok": k.ok, "args": list(k.args), "state": k.state} for k in v]
                 for hz, v in cks.items()}
    return {"checklist": checklist, "expect": {"supports": [{k: z[k] for k in keep} for z in lv["supports"]],
                       "resistances": [{k: z[k] for k in keep} for z in lv["resistances"]],
                       "atr_h1": lv["atr_h1"], "trend": {k: tr[k] for k in ("direction", "strength", "agreement")},
                       "trend_tf": tr["per_timeframe_code"], "buy_pressure_4h": bp,
                       "vol_regime": vreg, "trend_gold": {k: market_trend(fe, vreg)[k] for k in ("direction", "strength", "agreement")}},
            "cards": [card(daily, hz) for hz in ("WEEK", "MONTH")]}


def vreg_of(m15: pd.DataFrame) -> str:
    from goldquant.regime import classify, volatility_regime
    f = frame_features(m15)
    z = f["ret_z"].iloc[-1]
    return volatility_regime(classify(f), float(z) if z == z else 0.0)


def regime_cases(m15_rows: list) -> list:
    """Three shapes of the last bars, so every volatility state is exercised: as is, a shock, a steady trend."""
    base = frame(m15_rows).tail(700)
    shock = base.copy()
    shock.iloc[-1, shock.columns.get_loc("close")] *= 1.08
    shock.iloc[-1, shock.columns.get_loc("high")] = shock["close"].iloc[-1] * 1.001
    rng = np.random.default_rng(5)

    def reshaped(k: int, drift: float, sd: float, ar: float) -> pd.DataFrame:
        t = base.copy()
        c0 = float(t["close"].iloc[-k - 1])
        e = np.zeros(k)
        for i in range(k):
            e[i] = (ar * e[i - 1] if i else 0.0) + rng.normal(0, sd)
        path = c0 * np.exp(np.cumsum(drift + e))
        o = np.r_[c0, path[:-1]]
        t.iloc[-k:, t.columns.get_loc("close")] = path
        t.iloc[-k:, t.columns.get_loc("open")] = o
        t.iloc[-k:, t.columns.get_loc("high")] = np.maximum(o, path) * 1.0005
        t.iloc[-k:, t.columns.get_loc("low")] = np.minimum(o, path) * 0.9995
        return t
    trend = reshaped(150, 0.002, 0.001, 0.5)   # persistent drift -> STRONG_TREND
    wild = reshaped(60, 0.0, 0.02, 0.0)        # large swings without direction -> HIGH_VOL
    return [{"bars": rows(df), "vol_regime": vreg_of(df)} for df in (base, shock, trend, wild)]


RANGE_MODELS = Path(__file__).resolve().parents[2] / "models/range_models.json"


def strength_and_ranges(bars: dict, price: float, asset_kind: str) -> dict:
    """Strength model trained as the server trains it (once per UTC day, data known at 00:00), exported for the phone;
    the levels it scores; the same with a forced validated logistic model (to exercise that path); price ranges."""
    from goldquant import levels as LV
    from goldquant import price_range as PRG
    day = AS_OF.floor("D")
    piv = pd.concat([LV.pivots(bars[tf], tf) for tf in ("M15", "H1", "H4")])
    piv = piv[piv["known_at"] <= day]
    h1 = bars["H1"]
    m = LV.train_level_model(h1[h1.index + pd.Timedelta(minutes=60) <= day], piv, day.to_pydatetime())
    keep = ("price", "strength", "strength_label_ar", "hold_probability")
    lv3 = {k: bars[k] for k in ("M15", "H1", "H4")}

    def scored(model):
        r = LV.compute_levels(lv3, AS_OF.to_pydatetime(), price, model)
        return {k: [{x: z[x] for x in keep} for z in r[k]] for k in ("supports", "resistances")}
    out = {"strength_model": LV.export_model(m), "strength_levels": scored(m)}
    ev = LV.level_events(h1[h1.index + pd.Timedelta(minutes=60) <= day], piv)
    ev = ev[ev["label_known_at"] <= day]
    fit = LV._model().fit(ev[LV.FEATURES].to_numpy(), ev["hold"].to_numpy())
    mv = LV.LevelModel(fit, fit.decision_function(ev[LV.FEATURES].to_numpy()),
                       {"validated": True, "prob_calibrated": True, "n_events": len(ev)}, day.to_pydatetime())
    out["strength_model_v"] = LV.export_model(mv)
    out["strength_levels_v"] = scored(mv)
    models = json.loads(RANGE_MODELS.read_text())["assets"]
    src = "XAU" if asset_kind == "gold" else "SOL"
    rng_out = []
    for hz in ("4h", "24h", "1w"):
        prm = models[src][hz]["params"]
        r = PRG.live(prm, h1, AS_OF)
        rng_out.append({"params": prm, "expect": None if r is None else
                        {k: r[k] for k in ("horizon", "bars", "issued_at", "close_at_issue", "low", "high")}})
    out["ranges"] = rng_out
    return out


def brief_case(bars: dict, price: float, lv: dict, trend_dir: str, week: dict, table: dict | None) -> dict | None:
    """brief.build + events + the three attach_* on a scenario-history table, as the server does for a coin."""
    from types import SimpleNamespace as NS
    from goldquant import brief as BR
    from goldquant.px import px
    mk = lambda zs, pre: [NS(name=f"{pre}{i + 1}", price=z["price"]) for i, z in enumerate(zs)]  # noqa: E731
    levels = NS(supports=mk(lv["supports"], "S"), resistances=mk(lv["resistances"], "R"), atr_h1=lv["atr_h1"])
    wk = NS(horizon="WEEK", levels=NS(supports=mk(week["supports"], "S"), resistances=mk(week["resistances"], "R")))
    d = NS(quote=px(price), levels=levels, outlooks=[wk], market_trend=NS(direction=trend_dir),
           analyzed_at_utc=AS_OF.to_pydatetime())
    b = BR.build(d)
    if b is None:
        return None
    b.events = BR.events(d, bars["H1"])
    if table is not None:
        BR.attach_history(b, table, levels.atr_h1)
        sc = {x.kind: x.trigger for x in b.scenarios}
        BR.attach_first_touch(b, table, float(d.quote), sc.get("BEAR"), sc.get("BULL"), levels.atr_h1)
        BR.attach_outcome3(b, table, float(d.quote), sc.get("BEAR"), sc.get("BULL"), levels.atr_h1)
    return json.loads(b.model_dump_json())


def history_tables(seed: int, price: float, atr: float) -> tuple:
    """A scenario-history table computed by the server code on a synthetic hourly history at this asset's price
    scale, and the same table with every cell marked usable (so the attach paths are exercised)."""
    from goldquant import brief as BR
    rng = np.random.default_rng(seed + 500)
    n = 3000
    idx = pd.date_range(end=AS_OF.floor("h") - pd.Timedelta(hours=1), periods=n, freq="h", tz="UTC")
    vol = atr / price
    c = price * np.exp(np.cumsum(rng.normal(0, vol * 0.8, n)))
    o = np.r_[c[0], c[:-1]]
    h1 = pd.DataFrame({"open": o, "high": np.maximum(o, c) * (1 + rng.uniform(0, vol * 0.5, n)),
                       "low": np.minimum(o, c) * (1 - rng.uniform(0, vol * 0.5, n)), "close": c}, index=idx)
    t = BR.history_table(h1)
    t["outcome3"] = BR.outcome_table(h1, 24)
    forced = json.loads(json.dumps(t))
    for k, v in forced["first_touch"]["cells"].items():
        v[4] = True
    for k, v in forced["outcome3"]["cells"].items():
        if None not in v[:3]:
            v[8] = True
    for kind in ("BULL", "BEAR"):
        for k, v in forced[kind].items():
            if v[0] is None:
                forced[kind][k] = [0.5, 40]
    return t, forced


TOUCH_MODELS = Path(__file__).resolve().parents[2] / "models" / "touch_models.json"


def touch_case(h1: pd.DataFrame, price: float, asset_kind: str, params: dict | None = None) -> dict:
    """2026-12-07: touch probabilities on the phone. The stored parameters (gold: XAU, coins: ETH) are reused on --check
    so the weekly model refresh does not matter; prices cover every status (OK / AT_LEAST / AT_MOST / OUT_OF_RANGE)."""
    from goldquant import touch as TO
    if params is None:
        src = "XAU" if asset_kind == "gold" else "ETH"
        params = {h: x["model"] for h, x in json.loads(TOUCH_MODELS.read_text())["assets"][src].items() if x.get("model")}
    atr = float(TO.origin_features(h1)["atr"].iloc[-1])
    prices = [price + k * atr for k in (-30.0, -9.0, -2.5, -0.7, -0.2, 0.3, 1.2, 3.3, 7.5, 40.0)]
    return {"params": params, "prices": prices,
            "expect": {h: [TO.live(prm, h1, v, price) for v in prices] for h, prm in params.items()}}


def ranges_from(old: dict) -> list:
    """The ranges recomputed with the parameters stored in the fixture (the weekly model refresh must not matter)."""
    from goldquant import price_range as PRG
    h1 = frame(old["bars"]["H1"])
    out = []
    for r in old.get("ranges", []):
        x = PRG.live(r["params"], h1, AS_OF)
        out.append(None if x is None else {k: x[k] for k in ("horizon", "bars", "issued_at", "close_at_issue", "low", "high")})
    return out


def briefs_from(o: dict) -> dict:
    bars = {tf: frame(r) for tf, r in o["bars"].items()}
    e = o["expect"]
    lv = {"supports": e["supports"], "resistances": e["resistances"], "atr_h1": e["atr_h1"]}
    week = o["cards"][0]
    return {k: brief_case(bars, o["price"], lv, e["trend"]["direction"], week, tab)
            for k, tab in (("none", None), ("table", o["history"]), ("forced", o["history_forced"]))}


def case(base: float, seed: int, vol: float) -> dict:
    bars = market(base, seed, vol)
    price = float(bars["M15"]["close"].iloc[-1])
    daily = daily_bars(base, seed, vol)
    # round trip through the stored form, so the expectations are computed from exactly what the phone test reads
    b = {tf: rows(df) for tf, df in bars.items()}
    d = rows(daily)
    out = {"as_of": int(AS_OF.timestamp()), "price": price, "bars": b, "daily": d,
           **expect({tf: frame(r) for tf, r in b.items()}, frame(d), price)}
    out["regime_cases"] = regime_cases(b["M15"])
    t, forced = history_tables(seed, price, out["expect"]["atr_h1"])
    out["history"], out["history_forced"] = t, forced
    out["brief"] = briefs_from(out)
    out.update(strength_and_ranges({tf: frame(r) for tf, r in b.items()}, price, "gold" if base > 1000 else "crypto"))
    out["touch"] = touch_case(frame(b["H1"]), price, "gold" if base > 1000 else "crypto")
    return out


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
            new["regime"] = [vreg_of(frame(c["bars"])) for c in old.get("regime_cases", [])]
            if not same(old.get("brief"), briefs_from(old)):
                stale.append(f.name)
                continue
            sr = strength_and_ranges({tf: frame(r) for tf, r in old["bars"].items()}, old["price"],
                                     "gold" if old["price"] > 1000 else "crypto")
            keys = ("strength_model", "strength_levels", "strength_model_v", "strength_levels_v")
            if not same({k: old.get(k) for k in keys}, {k: sr[k] for k in keys}, 1e-4) or \
                    not same([r["expect"] for r in old.get("ranges", [])], ranges_from(old)):
                stale.append(f.name)
                continue
            t = old.get("touch")
            if t is None or not same(t["expect"], touch_case(frame(old["bars"]["H1"]), old["price"], "", t["params"])["expect"]):
                stale.append(f.name)
                continue
            if not same({k: old.get(k) for k in ("expect", "cards", "checklist")},
                        {k: new[k] for k in ("expect", "cards", "checklist")}) \
                    or new["regime"] != [c["vol_regime"] for c in old.get("regime_cases", [])]:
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
