#!/usr/bin/env python3
"""Fetch XRP / BNB / DOGE bars (1h from 2023-01, 15m from 2025-10) from Binance's public data mirror into market_data."""
import json, time, urllib.request
from datetime import datetime, timezone
from pathlib import Path
import pandas as pd
ROOT = Path(__file__).resolve().parents[2]
URL = "https://data-api.binance.vision/api/v3/klines?symbol={s}&interval={i}&startTime={t}&limit=1000"


def get(sym, iv, start):
    t = int(start.timestamp() * 1000); out = []
    while True:
        for _ in range(5):
            try:
                with urllib.request.urlopen(URL.format(s=sym, i=iv, t=t), timeout=30) as r:
                    rows = json.loads(r.read()); break
            except Exception as e:  # noqa: BLE001
                print("retry", sym, iv, e, flush=True); time.sleep(3)
        else:
            raise SystemExit("fetch failed")
        if not rows:
            break
        out += rows; t = rows[-1][0] + 1
        if len(rows) < 1000:
            break
    df = pd.DataFrame(out)
    return pd.DataFrame({"open_time": pd.to_datetime(df[0], unit="ms", utc=True), "open": df[1].astype(float),
                         "high": df[2].astype(float), "low": df[3].astype(float), "close": df[4].astype(float),
                         "volume": df[5].astype(float), "taker_buy_volume": df[9].astype(float)}).set_index("open_time")


for sym in ("XRPUSDT", "BNBUSDT", "DOGEUSDT"):
    for iv, start in (("1h", datetime(2023, 1, 1, tzinfo=timezone.utc)), ("15m", datetime(2025, 10, 1, tzinfo=timezone.utc))):
        df = get(sym, iv, start)
        d = ROOT / "market_data" / "crypto" / sym / iv
        d.mkdir(parents=True, exist_ok=True)
        for key, part in df.groupby(df.index.strftime("%Y-%m")):
            part.to_csv(d / f"{key}.csv.gz", compression="gzip")
        print(sym, iv, len(df), df.index[0], df.index[-1], flush=True)
