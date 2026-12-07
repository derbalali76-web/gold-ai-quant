"""beginner-ideas-0.7 (2026-12-07): ledger/chances.py = touch.live and the outcome3 reading, without numpy."""
import importlib.util
import json
from pathlib import Path

import numpy as np
import pandas as pd

from goldquant import touch as TO

ROOT = Path(__file__).resolve().parents[2]
spec = importlib.util.spec_from_file_location("chances", ROOT / "ledger" / "chances.py")
C = importlib.util.module_from_spec(spec); spec.loader.exec_module(C)


def _h1(n=900, seed=11):
    i = pd.date_range("2026-08-01", periods=n, freq="h", tz="UTC")
    c = 3000 * np.exp(np.cumsum(np.random.default_rng(seed).normal(0, 0.003, n)))
    h = c * (1 + np.abs(np.random.default_rng(seed + 1).normal(0, 0.002, n)))
    lo = c * (1 - np.abs(np.random.default_rng(seed + 2).normal(0, 0.002, n)))
    return pd.DataFrame({"open": c, "high": h, "low": lo, "close": c}, index=i)


def test_touch_copy_matches_touch_py():
    params = json.loads((ROOT / "models" / "touch_models.json").read_text())["assets"]["XAU"]["24"]["model"]
    h1 = _h1()
    bars = [[t.strftime("%Y-%m-%dT%H:%M:%SZ"), r.open, r.high, r.low, r.close] for t, r in h1.iterrows()]
    px = float(h1.close.iloc[-1])
    atr = float(TO.origin_features(h1)["atr"].iloc[-1])
    n = 0
    for k in (-6, -3, -1.5, -0.6, -0.2, 0.4, 1.1, 2.5, 5):
        v = px + k * atr
        exp = TO.live(params, h1, v, px)
        got = C.touch_live(params, bars, v, px)
        if exp is None or exp.get("probability") is None:
            assert got is None
            continue
        assert abs(got - exp["probability"]) <= 0.0011, (k, got, exp)
        n += 1
    assert n >= 6


def test_outcome_cell_and_sources():
    hist = {"assets": {"ETH": {"outcome3": {"cells": {"1.0|1.5": [0.3, 0.5, 0.2, 900, 0.3, 0.5, 0.2, 180, True],
                                                      "2.0|1.5": [0.2, 0.6, 0.2, 900, 0.2, 0.6, 0.2, 180, False]}}}}}
    idea = {"kind": "WAIT_DIP", "buy_at": 100.0, "sell_at": 101.5, "invalid": 99.0, "support_price": 99.5}
    out = C.tested("ETH", idea, 103.0, 1.0, None, touch_models={"assets": {}}, history=hist)
    assert out["p_bounce"] == 0.5 and out["p_break"] == 0.3 and out["chance_src"] == {"reach": "reach-0.1", "bounce": "outcome3"}
    idea2 = dict(idea, invalid=98.0)  # a = 2.0: cell not usable -> 0.5 constants stay
    out2 = C.tested("ETH", idea2, 103.0, 1.0, None, touch_models={"assets": {}}, history=hist)
    assert "p_bounce" not in out2 and out2["chance_src"]["bounce"] == "support-0.1"
    assert C.outcome_cell(hist["assets"]["ETH"], 1.2, 1.4) == (0.3, 0.5, 0.2)
    assert C.outcome_cell(hist["assets"]["ETH"], 1.3, 1.5) is None  # 0.3 from the grid
