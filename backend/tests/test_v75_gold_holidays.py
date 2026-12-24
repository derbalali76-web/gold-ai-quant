"""owner 2026-12-24: gold exchange holidays close the market like the weekend (CME Globex full closures)."""
import sys
from datetime import datetime, timezone
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from goldquant.market_hours import gold_holiday  # noqa: E402


def U(*a):
    return datetime(*a, tzinfo=timezone.utc)


def test_holidays_and_reopen():
    assert gold_holiday(U(2026, 12, 25, 12)) == "Christmas"
    assert gold_holiday(U(2027, 1, 1, 3)) == "New Year"
    assert gold_holiday(U(2027, 3, 26, 15)) == "Good Friday"
    assert gold_holiday(U(2026, 12, 24, 12)) is None        # Christmas Eve: an early close, not a holiday
    assert gold_holiday(U(2026, 12, 28, 12)) is None
    assert gold_holiday(U(2027, 1, 1, 22, 30)) is None      # next session opens at 22:00 UTC
    assert gold_holiday(datetime(2026, 12, 25, 12)) == "Christmas"   # naive = UTC
