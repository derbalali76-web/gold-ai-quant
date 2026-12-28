"""2026-12-28: a real move after a quiet holiday is not a feed error; a bad tick still blocks."""
from datetime import timedelta
import numpy as np
import pandas as pd
from goldquant.reliability import firewall as FW


def _bars(moves):
    rng = np.random.default_rng(3)
    r = np.r_[rng.normal(0, 0.0012, 1800), rng.normal(0, 0.00016, 200), moves]      # normal weeks, then a quiet holiday
    c = 3600 * np.exp(np.cumsum(r)); o = np.r_[c[0], c[:-1]]
    i = pd.date_range("2026-12-01", periods=len(c), freq="15min", tz="UTC")
    return pd.DataFrame({"open": o, "high": np.maximum(o, c) + .1, "low": np.minimum(o, c) - .1, "close": c}, index=i)


def _check(df):
    return FW.check_market(None, {"M15": df}, df.index[-1].to_pydatetime() + timedelta(minutes=16), 6.0, False)


def test_real_moves_after_a_quiet_holiday_pass():
    assert _check(_bars([.0045, .0002, -.0037, .0005, -.0003, -.003, .0002, .0001])).passed


def test_a_release_the_price_stays_at_passes_with_a_warning():
    r = _check(_bars([.03, .0004, .0002, -.0003, .0001]))
    assert r.passed and r.warnings


def test_a_bad_tick_still_blocks():
    assert not _check(_bars([.0002, .03, -.03, .0001, .0002, -.0001])).passed
