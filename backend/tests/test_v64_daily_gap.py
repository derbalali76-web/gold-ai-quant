"""2026-12-21: gold MONTH got «cancel at 1391» — recent daily bars glued to 2019 bars. A holed daily series gives no
WEEK / MONTH analysis instead of levels from another era."""
from datetime import datetime, timezone

import numpy as np
import pandas as pd

from goldquant import outlook as OL


def _daily(idx, base):
    r = np.random.default_rng(1)
    c = base + np.cumsum(r.normal(0, base * 0.006, len(idx)))
    return pd.DataFrame({"open": c, "high": c * 1.004, "low": c * 0.996, "close": c, "tick_volume": 0.0}, index=idx)


def test_holed_series_gives_no_month_levels():
    old = _daily(pd.bdate_range("2017-01-02", "2019-07-31", tz="UTC"), 1300.0)
    new = _daily(pd.bdate_range("2026-11-10", "2026-12-18", tz="UTC"), 3700.0)
    d = pd.concat([old, new])
    views = OL.compute(d, datetime(2026, 12, 19, 1, tzinfo=timezone.utc))
    assert all(v.action == "UNAVAILABLE" and v.levels is None for v in views)


def test_contiguous_series_still_analysed():
    d = _daily(pd.bdate_range("2024-06-03", "2026-12-18", tz="UTC"), 3000.0)
    views = OL.compute(d, datetime(2026, 12, 19, 1, tzinfo=timezone.utc))
    assert any(v.action != "UNAVAILABLE" for v in views)
