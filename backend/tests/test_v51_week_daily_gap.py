"""beginner-ideas-0.6 (2026-12-06): WEEK / MONTH gaps and cancel levels from a daily range (ATR(H1) × √24)."""
import importlib.util
import sys
from datetime import datetime, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
spec = importlib.util.spec_from_file_location("ideas06", ROOT / "ledger" / "ideas.py")
I = importlib.util.module_from_spec(spec); sys.modules["ideas06"] = I; spec.loader.exec_module(I)


def test_week_uses_daily_range_hours_unchanged(tmp_path):
    now = datetime(2026, 12, 7, 12, tzinfo=timezone.utc)
    # holder, trend DOWN: 70 − 68 = 2 is above the hourly gap (0.5) but below the daily one (0.5 × √24 ≈ 2.45)
    o = lambda h: {"horizon": h, "trend": "DOWN", "supports": [68.0], "resistances": [76.0]}  # noqa: E731
    snap = {"price": 70.0, "as_of": now.strftime("%Y-%m-%dT%H:%M:%SZ"), "mode": "LIVE", "atr_h1": 0.5,
            "outlooks": [o("HOURS"), o("WEEK"), o("MONTH")]}
    lines = []
    I.record({"SOL": snap}, tmp_path, now, lines)
    got = {(e["data"]["horizon"], e["data"]["mode"]): e["data"] for e in lines}
    assert got[("HOURS", "holder")]["kind"] == "SELL_REBUY" and got[("HOURS", "holder")]["atr_used"] == 0.5
    for h in ("WEEK", "MONTH"):
        d = got[(h, "holder")]
        assert d["kind"] == "HOLD_SELL_ABOVE" and abs(d["atr_used"] - 0.5 * 24 ** 0.5) < 1e-12
        assert d["version"] == "beginner-ideas-0.6" and d["atr_h1"] == 0.5
