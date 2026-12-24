import sys
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "ledger"))
import noise as N  # noqa: E402


def bars(closes, spread=1.0):
    return [[f"2026-12-01T{i % 24:02d}:00:00Z", c, c + spread, c - spread, c] for i, c in enumerate(closes)]


def test_trend_up_is_seen_and_down_call_against_it_is_hidden():
    b = bars([100 + i * 0.5 for i in range(120)])
    nz = N.evaluate(b)
    assert nz["higher"] == "UP" and nz["range"] is False
    N.HIST["T"] = b
    idea = {"forecast": "DOWN", "level": 150.0, "other": 162.0, "price": 156.0}
    assert N.allows("T", b[-1][0], idea) is False          # against the 2-day trend, not confirmed
    assert N.allows("T", b[-1][0], {**idea, "forecast": "UP", "level": 162.0, "other": 150.0, "price": 160.0}) is True


def test_middle_is_hidden_edges_shown():
    import math
    b = bars([100 + math.sin(i / 3) for i in range(120)], spread=0.8)
    N.HIST["R"] = b
    mid = {"forecast": "UP", "level": 102.0, "other": 98.0, "price": 100.0}
    edge = {**mid, "price": 98.4}
    assert N.allows("R", b[-1][0], mid) is False and N.allows("R", b[-1][0], edge) is True


def test_missing_data_keeps_old_behaviour():
    assert N.allows("X", "2026-12-01T00:00:00Z", {"forecast": "UP"}) is True
