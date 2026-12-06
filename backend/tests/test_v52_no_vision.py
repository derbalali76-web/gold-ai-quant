"""2026-12-06 (owner): nothing of the app is built on the Binance Vision datasets (non-commercial licence)."""
from pathlib import Path

import pandas as pd

from goldquant.providers import binance_archive as BA

ROOT = Path(__file__).resolve().parents[2]


class FakeHttp:
    def __init__(self):
        self.calls = []

    def get(self, url, params=None):
        self.calls.append((url, dict(params)))
        t, stop, step = params["startTime"], params["endTime"], BA.STEP_MS[params["interval"]]
        rows = []
        while t <= stop and len(rows) < params["limit"]:
            rows.append([t, "1", "2", "0.5", "1.5", "10", t + step - 1, "0", 5, "4", "0", "0"])
            t += step
        return type("R", (), {"text": __import__("json").dumps(rows)})()


def test_history_comes_from_the_public_api_with_paging():
    http = FakeHttp()
    arc = BA.BinanceArchive(http=http)
    df = arc.klines_month("BTCUSDT", "1h", 2024, 3)  # 31 days = 744 bars, one call
    assert len(df) == 744 and df.index[0] == pd.Timestamp("2024-03-01", tz="UTC")
    assert list(df.columns) == ["open", "high", "low", "close", "volume", "taker_buy_volume"]
    assert df["taker_buy_volume"].iloc[0] == 4.0
    assert all(u == BA.PUBLIC for u, _ in http.calls)
    http.calls.clear()
    m = arc.klines_month("BTCUSDT", "15m", 2024, 3)  # 2976 bars = 3 calls of 1000
    assert len(http.calls) == 3 and m.index.is_monotonic_increasing


def test_futures_datasets_are_off():
    arc = BA.BinanceArchive(http=FakeHttp())
    assert arc.funding_month("BTCUSDT", 2024, 1).empty and arc.metrics_day("BTCUSDT", pd.Timestamp("2024-01-01").date()).empty


def test_no_code_downloads_the_vision_datasets():
    hits = []
    for p in list((ROOT / "backend").rglob("*.py")) + list((ROOT / "trade_engine").rglob("*.py")) + \
            list((ROOT / "ledger").rglob("*.py")) + list((ROOT / ".github").rglob("*.yml")):
        if "tests" in p.parts:
            continue
        t = p.read_text(encoding="utf-8", errors="ignore")
        if "data.binance.vision/data" in t and "collect.py" not in p.name:
            hits.append(str(p))
    assert hits == []
    assert not (ROOT / "market_data" / "crypto" / "BTCUSDT" / "funding").exists()
