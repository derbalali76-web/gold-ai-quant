"""Owner 2026-12-04: XRP, BNB, DOGE added; cheap coins keep enough decimals for levels to mean something."""
import numpy as np
import pandas as pd

from goldquant import crypto_engine as CE
from goldquant import push as PU
from goldquant.planner import ASSET_COST
from goldquant.px import px


def test_px_keeps_two_decimals_for_existing_assets_and_more_for_cheap_coins():
    assert px(3672.456) == 3672.46 and px(68.3449) == 68.34 and px(612.5) == 612.5
    assert px(2.345678) == 2.3457
    assert px(0.1834567) == 0.183457


def test_new_assets_registered_everywhere():
    for a, s in (("XRP", "XRPUSDT"), ("BNB", "BNBUSDT"), ("DOGE", "DOGEUSDT")):
        assert CE.ASSETS[a] == s and PU.SYMBOLS[a] == s and a in PU.ASSETS and ASSET_COST[s] > 0


def _feed(base, seed=3):
    rng = np.random.default_rng(seed)

    class Feed:
        def bars(self, sym, tf, as_of, limit=1000):
            m = {"M15": 15, "M30": 30, "H1": 60, "H4": 240, "1d": 1440}[tf]
            idx = pd.date_range(end=pd.Timestamp(as_of).floor(f"{m}min") - pd.Timedelta(minutes=m), periods=600,
                                freq=f"{m}min", tz="UTC")
            c = base * np.exp(np.cumsum(rng.normal(0, 0.003, len(idx))))
            o = np.r_[c[0], c[:-1]]
            return pd.DataFrame({"open": o, "high": np.maximum(o, c) * 1.002, "low": np.minimum(o, c) * 0.998,
                                 "close": c, "volume": 1.0, "tick_volume": 1.0, "taker_buy_volume": 0.5}, index=idx)
    return Feed()


def test_doge_price_and_atr_are_not_rounded_away():
    now = pd.Timestamp("2026-12-04 12:00", tz="UTC").to_pydatetime()
    d = CE.decide("DOGE", _feed(0.18), now)
    assert d.instrument == "DOGE/USD" and d.quote is not None and 0.05 < d.quote < 1
    assert round(d.quote, 2) != d.quote  # six decimals kept
    atr = d.levels.atr_h1
    assert atr and 0 < atr < 0.05 and round(atr, 3) != atr  # ATR drives every distance in the app


def test_public_snapshot_for_new_coin(tmp_path, monkeypatch):
    from fastapi.testclient import TestClient
    from goldquant.api import create_app, Settings
    monkeypatch.setenv("GOLDQUANT_BG_REFRESH", "0")
    monkeypatch.setattr(CE, "CryptoFeed", lambda: _feed(2.1, 5))
    c = TestClient(create_app(str(tmp_path / "g.db"), settings=Settings.from_env(str(tmp_path))))
    s = c.get("/public/snapshot?asset=XRP").json()
    assert s["asset"] == "XRP" and s["symbol"] == "XRPUSDT" and len(s["bars"]["H1"]) == 120
    assert c.get("/range?asset=BNB").status_code in (200, 401)


# ---------------------------------------------------------------- ledger: ideas for the newer coins
def _ideas():
    import importlib.util
    import sys
    from pathlib import Path
    root = Path(__file__).resolve().parents[2]
    sys.path.insert(0, str(root / "ledger"))
    spec = importlib.util.spec_from_file_location("ideas47", root / "ledger" / "ideas.py")
    m = importlib.util.module_from_spec(spec); sys.modules["ideas47"] = m; spec.loader.exec_module(m)
    return m


def test_ledger_keeps_bars_and_records_ideas_for_new_coins(tmp_path):
    import json
    from datetime import datetime, timezone
    I = _ideas()
    assert {"XRP", "BNB", "DOGE"} <= set(I.ASSETS) and I.FEE["DOGE"] > 0 and "DOGE" in I.FOLLOWS_BTC
    now = datetime(2026, 12, 4, 13, 5, tzinfo=timezone.utc)
    snap = {"price": 0.18, "as_of": "2026-12-04T13:00:00Z", "mode": "LIVE", "atr_h1": 0.0012,
            "buy_pressure_4h": 0.55,
            "bars": {"H1": [["2026-12-04T11:00:00+00:00", 0.181, 0.182, 0.179, 0.18],
                            ["2026-12-04T12:00:00+00:00", 0.18, 0.1812, 0.1795, 0.1801]]},
            "outlooks": [{"horizon": "HOURS", "trend": "UP", "supports": [0.1785], "resistances": [0.1840]}]}
    inp = tmp_path / "in"; inp.mkdir()
    (inp / "snap_DOGE.json").write_text(json.dumps(snap))
    st = I.apply(str(inp), str(tmp_path), now)
    bars = json.loads((tmp_path / "bars_DOGE_H1.json").read_text())
    assert [r[0] for r in bars] == ["2026-12-04T11:00:00Z", "2026-12-04T12:00:00Z"] and bars[1][4] == 0.1801
    lines = [json.loads(x) for x in (tmp_path / I.FILE).read_text().splitlines()]
    assert any(e["kind"] == "IDEA" and e["data"]["asset"] == "DOGE" for e in lines) and st["last_run"]["added"] >= 1
    I.apply(str(inp), str(tmp_path), now)  # same bars again: no duplicates
    assert len(json.loads((tmp_path / "bars_DOGE_H1.json").read_text())) == 2


def test_portfolio_keeps_its_pre_registered_four():
    import importlib.util
    import sys
    from pathlib import Path
    root = Path(__file__).resolve().parents[2]
    sys.path.insert(0, str(root / "ledger"))
    spec = importlib.util.spec_from_file_location("pf47", root / "ledger" / "portfolio.py")
    m = importlib.util.module_from_spec(spec); sys.modules["pf47"] = m; spec.loader.exec_module(m)
    assert m.ASSETS == ("XAU", "BTC", "ETH", "SOL", "XRP", "BNB", "DOGE")  # owner added the three on 2026-12-08
    assert m.SINCE["DOGE"] == "2026-12-08" and m.SINCE["XAU"] == "2026-12-08"  # 0.2: all start together
