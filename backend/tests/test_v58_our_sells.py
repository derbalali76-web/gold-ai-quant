"""our-sells-0.1 (owner 2026-12-11): the holder's «بِع عند X» — sold at X, bought back after −T, trailing; else OPEN."""
import json
import sys
from datetime import datetime, timedelta, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "ledger"))
import ideas as I  # noqa: E402
import oursells as OS  # noqa: E402

T0 = datetime(2026, 12, 10, 0, tzinfo=timezone.utc)


def _iso(t):
    return t.strftime("%Y-%m-%dT%H:%M:%SZ")


def _bars(rows):
    return [[_iso(T0 + timedelta(hours=k)), *r] for k, r in enumerate(rows)]


def _idea(tmp_path, lines, sell=100.0):
    idea = {"asset": "SOL", "horizon": "HOURS", "mode": "holder", "kind": "HOLD_SELL_ABOVE", "rule": "VIEW-1.1",
            "sell_at": sell, "expires": _iso(T0 + timedelta(hours=24)), "strength": "STRONG", "version": "beginner-ideas-1.2"}
    I._append(tmp_path / I.FILE, lines, "IDEA", idea, T0)


def test_sold_at_the_level_then_bought_back_lower(tmp_path):
    lines = []
    _idea(tmp_path, lines)
    f = tmp_path / I.BARS["SOL"]
    f.write_text(json.dumps(_bars([[99, 99.5, 98.5, 99]])))
    OS.apply(str(tmp_path), T0 + timedelta(hours=1))
    rows = [[99, 99.5, 98.5, 99], [99.4, 100.3, 99.3, 99.9],     # reaches 100: sold at 100
            [99.9, 99.9, 99.2, 99.3],                            # under 99.35 (−0.65 %): trough 99.2
            [99.3, 99.25, 98.9, 99.0],                           # lower: trough 98.9 (never back over 99.35)
            [99.0, 99.5, 99.0, 99.4]]                            # up 0.4 % from the trough (99.2956) → bought back
    f.write_text(json.dumps(_bars(rows)))
    out = OS.apply(str(tmp_path), T0 + timedelta(hours=6))
    w = out["wins"][0]
    assert w["entry"] == 100.0 and abs(w["exit"] - 98.9 * 1.004) < 1e-6 and w["pnl_pct"] > 0 and w["waited"]
    assert out["total"]["wins"] == 1 and out["total"]["open"] == 0


def test_the_price_keeps_rising_stays_open(tmp_path):
    lines = []
    _idea(tmp_path, lines)
    f = tmp_path / I.BARS["SOL"]
    f.write_text(json.dumps(_bars([[99, 99.5, 98.5, 99]])))
    OS.apply(str(tmp_path), T0 + timedelta(hours=1))
    f.write_text(json.dumps(_bars([[99, 99.5, 98.5, 99], [99.4, 100.3, 99.3, 100.2], [100.2, 101.5, 100.1, 101.4]])))
    out = OS.apply(str(tmp_path), T0 + timedelta(hours=3))
    o = out["open"][0]
    assert out["total"]["wins"] == 0 and o["now_pct"] < 0 and abs(o["target"] - 99.35) < 1e-9
