"""Gold exchange holidays (owner 2026-12-24): CME Globex full-closure days, by UTC date, until the 22:00 UTC reopen.

Source: cmegroup.com/trading-hours (Christmas 2026, New Year 2027, Good Friday 2027, Christmas observed 2027).
Keep in step with android/.../GoldHours.kt. Add the next year's days each December. Early closes are not listed:
the stale-quote check stops the analysis when the price stops coming."""
from __future__ import annotations

from datetime import date, datetime, timezone

GOLD_HOLIDAYS: dict[date, str] = {
    date(2026, 12, 25): "Christmas",
    date(2027, 1, 1): "New Year",
    date(2027, 3, 26): "Good Friday",
    date(2027, 12, 24): "Christmas",
}


def gold_holiday(ts: datetime) -> str | None:
    t = ts.astimezone(timezone.utc) if ts.tzinfo else ts.replace(tzinfo=timezone.utc)
    name = GOLD_HOLIDAYS.get(t.date())
    return name if name and t.hour < 22 else None
