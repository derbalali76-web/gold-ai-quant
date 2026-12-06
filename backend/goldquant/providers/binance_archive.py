"""Binance spot history for research and models — since 2026-12-06 from the PUBLIC MARKET-DATA API only.

The Binance Vision datasets (data.binance.vision ZIP files) are licensed for non-commercial use only, so the app no
longer downloads them (owner's decision): BinanceArchive keeps its interface but fetches /api/v3/klines. The ZIP
parsers below are kept only for reading old files in tests.

Spot klines carry REAL exchange volume and taker-buy volume (who initiated the trades) — what spot gold lacks.
USD-M perpetual funding-rate history is published the same way.
Note: Binance blocks its trading API (api.binance.com) from US IPs (HTTP 451); the archive and the public
market-data mirror data-api.binance.vision are used instead. Since 2025 spot files use microsecond timestamps.
"""
from __future__ import annotations

import io
import zipfile
from datetime import date
from typing import Optional

import pandas as pd

from .http import HttpClient, HttpError, RateLimiter

LIVE = "https://data-api.binance.vision/api/v3"
CRYPTO = {"BTCUSDT": "BTC/USD", "ETHUSDT": "ETH/USD", "SOLUSDT": "SOL/USD"}
KLINE_COLS = ["open_time", "open", "high", "low", "close", "volume", "close_time", "quote_volume", "trades",
              "taker_buy_volume", "taker_buy_quote_volume", "ignore"]


def _ts(v: pd.Series) -> pd.DatetimeIndex:
    v = pd.to_numeric(v, errors="coerce")
    unit = "us" if v.dropna().median() > 1e14 else "ms"  # spot switched to microseconds in 2025
    return pd.to_datetime(v, unit=unit, utc=True)


def parse_klines_zip(payload: bytes) -> pd.DataFrame:
    with zipfile.ZipFile(io.BytesIO(payload)) as z:
        raw = z.read(z.namelist()[0]).decode("utf-8")
    first = raw.split("\n", 1)[0]
    header = 0 if first[:1].isalpha() else None
    df = pd.read_csv(io.StringIO(raw), header=header, names=None if header == 0 else KLINE_COLS)
    df.columns = [c.strip().lower() for c in df.columns]
    if "count" in df.columns and "trades" not in df.columns:
        df = df.rename(columns={"count": "trades"})
    out = pd.DataFrame({k: pd.to_numeric(df[k], errors="coerce") for k in
                        ("open", "high", "low", "close", "volume", "taker_buy_volume")})
    out.index = _ts(df["open_time"])
    out.index.name = "open_time"
    out = out.dropna(subset=["open", "high", "low", "close"])
    return out[~out.index.duplicated()].sort_index()


def parse_funding_zip(payload: bytes) -> pd.DataFrame:
    with zipfile.ZipFile(io.BytesIO(payload)) as z:
        raw = z.read(z.namelist()[0]).decode("utf-8")
    df = pd.read_csv(io.StringIO(raw))
    df.columns = [c.strip().lower() for c in df.columns]
    tcol = "calc_time" if "calc_time" in df.columns else df.columns[0]
    rcol = "last_funding_rate" if "last_funding_rate" in df.columns else df.columns[-1]
    out = pd.DataFrame({"funding": pd.to_numeric(df[rcol], errors="coerce")})
    out.index = _ts(df[tcol])
    return out.dropna().sort_index()


def parse_metrics_zip(payload: bytes) -> pd.DataFrame:
    """USD-M futures 5-minute metrics -> hourly (last value in each hour, stamped at the hour's OPEN like klines,
    so the value is known at that bar's close)."""
    with zipfile.ZipFile(io.BytesIO(payload)) as z:
        raw = z.read(z.namelist()[0]).decode("utf-8")
    df = pd.read_csv(io.StringIO(raw))
    df.columns = [c.strip().lower() for c in df.columns]
    t = pd.to_datetime(df["create_time"], utc=True)
    keep = {"sum_open_interest": "oi", "sum_toptrader_long_short_ratio": "top_ls_ratio",
            "sum_taker_long_short_vol_ratio": "taker_ls_ratio"}
    out = pd.DataFrame({v: pd.to_numeric(df[k], errors="coerce") for k, v in keep.items() if k in df.columns})
    out.index = t
    # a 5-min snapshot stamped hh:05..hh+1:00 belongs to the hour ending hh+1:00 -> bar opened at hh:00
    out = out.groupby((out.index - pd.Timedelta(seconds=1)).floor("h")).last()
    out.index.name = "open_time"
    return out.dropna(how="all")


def months(start: date, end: date) -> list[tuple[int, int]]:
    y, m, out = start.year, start.month, []
    while (y, m) <= (end.year, end.month):
        out.append((y, m))
        y, m = (y + 1, 1) if m == 12 else (y, m + 1)
    return out


def parse_book_depth_zip(payload: bytes) -> pd.DataFrame:
    """USD-M futures order-book depth snapshots (data.binance.vision .../bookDepth): cumulative notional within
    +-p % of the price. Returns one row per snapshot time with bid/ask notional at 1, 2 and 5 %."""
    import io as _io
    import zipfile as _zf
    with _zf.ZipFile(_io.BytesIO(payload)) as z:
        name = z.namelist()[0]
        df = pd.read_csv(z.open(name))
    cols = {c.lower(): c for c in df.columns}
    t = cols.get("timestamp") or df.columns[0]
    pc = cols.get("percentage") or df.columns[1]
    nc = cols.get("notional") or df.columns[3]
    ts = pd.to_datetime(df[t], utc=True, errors="coerce")
    if ts.isna().all():  # epoch milliseconds
        ts = pd.to_datetime(pd.to_numeric(df[t], errors="coerce"), unit="ms", utc=True)
    d = pd.DataFrame({"t": ts, "p": pd.to_numeric(df[pc], errors="coerce"),
                      "n": pd.to_numeric(df[nc], errors="coerce")}).dropna()
    out = {}
    for lvl in (1, 2, 5):
        b = d[d["p"] == -lvl].groupby("t")["n"].last()
        a = d[d["p"] == lvl].groupby("t")["n"].last()
        out[f"bid{lvl}"], out[f"ask{lvl}"] = b, a
    o = pd.DataFrame(out).dropna().sort_index()
    o.index.name = "time"
    return o


PUBLIC = "https://data-api.binance.vision/api/v3/klines"  # Binance's public market-data API (not the Vision datasets)
STEP_MS = {"1m": 60_000, "15m": 900_000, "30m": 1_800_000, "1h": 3_600_000, "4h": 14_400_000, "1d": 86_400_000}


def parse_api_klines(rows: list) -> pd.DataFrame:
    """/api/v3/klines rows -> the same frame parse_klines_zip gives (open_time index, OHLC, volume, taker-buy)."""
    if not rows:
        return pd.DataFrame()
    out = pd.DataFrame([[float(r[1]), float(r[2]), float(r[3]), float(r[4]), float(r[5]), float(r[9])] for r in rows],
                       columns=["open", "high", "low", "close", "volume", "taker_buy_volume"])
    out.index = pd.to_datetime([int(r[0]) for r in rows], unit="ms", utc=True)
    out.index.name = "open_time"
    return out[~out.index.duplicated()].sort_index()


class BinanceArchive:
    """2026-12-06 (owner): the Binance Vision datasets (data.binance.vision ZIP files) exclude commercial use, so
    nothing of the app may be built on them any more. Same interface, now served by the public market-data API
    (spot klines only, with taker-buy volume). Futures-only datasets (funding, metrics, order-book depth) have no
    equivalent there and return nothing: the research that used them is off."""

    def __init__(self, http: Optional[HttpClient] = None):
        self.http = http or HttpClient(limiter=RateLimiter(calls=5, period=2.0), retries=3, backoff=2.0, timeout=60.0)
        self.errors: list[str] = []

    def _range(self, symbol: str, interval: str, start: pd.Timestamp, end: pd.Timestamp) -> pd.DataFrame:
        """Closed bars with open time in [start, end), 1000 per call."""
        import json
        step = STEP_MS[interval]
        t, stop = int(start.timestamp() * 1000), int(end.timestamp() * 1000)
        now = int(pd.Timestamp.now(tz="UTC").timestamp() * 1000)
        rows: list = []
        while t < stop:
            try:
                got = json.loads(self.http.get(PUBLIC, params={"symbol": symbol, "interval": interval, "startTime": t,
                                                               "endTime": stop - 1, "limit": 1000}).text)
            except HttpError as exc:
                self.errors.append(f"{symbol} {interval} {t}: {exc}")
                break
            if not got:
                break
            rows += [r for r in got if int(r[0]) + step <= now]
            t = int(got[-1][0]) + step
            if len(got) < 1000:
                break
        return parse_api_klines(rows)

    def klines_month(self, symbol: str, interval: str, y: int, m: int) -> pd.DataFrame:
        s = pd.Timestamp(y, m, 1, tz="UTC")
        return self._range(symbol, interval, s, s + pd.DateOffset(months=1))

    def klines_day(self, symbol: str, interval: str, d: date) -> pd.DataFrame:
        s = pd.Timestamp(d, tz="UTC")
        return self._range(symbol, interval, s, s + pd.Timedelta(days=1))

    def metrics_day(self, symbol: str, d: date) -> pd.DataFrame:
        return pd.DataFrame()

    def book_depth_day(self, symbol: str, d: date) -> pd.DataFrame:
        return pd.DataFrame()

    def funding_month(self, symbol: str, y: int, m: int) -> pd.DataFrame:
        return pd.DataFrame()
