"""OD_PREREG (outcome3-days-0.1.0, 2026-12-07): the week / month tables."""
import numpy as np
import pandas as pd

from goldquant import brief as BR


def _days(n, seed=3):
    i = pd.date_range("2019-01-01", periods=n, freq="D", tz="UTC")
    c = 100 * np.exp(np.cumsum(np.random.default_rng(seed).normal(0, 0.02, n)))
    return pd.DataFrame({"open": c, "high": c * 1.012, "low": c * 0.988, "close": c}, index=i)


def test_tables_follow_the_preregistration():
    t = BR.outcome_days_tables(_days(2400), "crypto")
    assert set(t) == {"WEEK", "MONTH"}
    assert t["WEEK"]["version"] == BR.OD_VERSION and t["WEEK"]["window_hours"] == 7 and t["MONTH"]["window_hours"] == 30
    g = BR.outcome_days_tables(_days(2400), "gold")
    assert (g["WEEK"]["window_hours"], g["MONTH"]["window_hours"]) == (5, 22)
    c = next(iter(t["WEEK"]["cells"].values()))
    assert len(c) == 9 and abs(sum(c[:3]) - 1) < 0.01
    # six years only, at least 1000 daily bars
    assert t["WEEK"]["days"] <= 365 * BR.OD_YEARS
    assert BR.outcome_days_tables(_days(900), "crypto")["WEEK"]["cells"] == {}


def test_hours_table_unchanged_by_the_new_parameters():
    i = pd.date_range("2024-01-01", periods=3000, freq="h", tz="UTC")
    c = 100 * np.exp(np.cumsum(np.random.default_rng(5).normal(0, 0.003, 3000)))
    h1 = pd.DataFrame({"open": c, "high": c * 1.002, "low": c * 0.998, "close": c}, index=i)
    a = BR.outcome_table(h1, 24)
    assert a["version"] == BR.OC_VERSION and a["window_hours"] == 24 and a["cells"]


def test_daily_from_hourly_keeps_full_days():
    i = pd.date_range("2024-01-01", periods=24 * 3 + 5, freq="h", tz="UTC")
    h1 = pd.DataFrame({"open": 1.0, "high": 2.0, "low": 0.5, "close": 1.5}, index=i)
    assert len(BR.daily_from_hourly(h1)) == 3  # the 5-hour day is dropped
