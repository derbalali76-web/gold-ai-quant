#!/usr/bin/env python3
"""Order-book depth history (owner 2026-12-04: «بوتات وخوارزميات صناع السوق» → test order-flow data).

Source: Binance public archive, USDⓈ-M futures daily `bookDepth` files (free, no key): snapshots every ~30 s of the
cumulative notional within ±1 %, ±2 %, ±3 %, ±4 %, ±5 % of the price (negative = bids). Aggregated per UTC hour:
  bid_k, ask_k  = mean cumulative notional (USD) within k % on each side, k in 1, 2, 5
  imb_k         = mean of (bid − ask) / (bid + ask) within k %  (> 0 = more buyers resting under the price)
Output: market_data/crypto/<SYM>/bookdepth/<YYYY-MM>.csv.gz (hourly rows). Standard library + pandas.
"""
from __future__ import annotations

import concurrent.futures as cf
import io
import sys
import urllib.request
import zipfile
from datetime import date, timedelta
from pathlib import Path

import pandas as pd

BASE = "https://data.binance.vision/data/futures/um/daily/bookDepth"
SYMS = ("BTCUSDT", "ETHUSDT", "SOLUSDT")
KS = (1, 2, 5)


def day(sym: str, d: date) -> pd.DataFrame | None:
    url = f"{BASE}/{sym}/{sym}-bookDepth-{d:%Y-%m-%d}.zip"
    for _ in range(3):
        try:
            with urllib.request.urlopen(url, timeout=60) as r:
                z = zipfile.ZipFile(io.BytesIO(r.read()))
            f = pd.read_csv(z.open(z.namelist()[0]))
            break
        except urllib.error.HTTPError as e:
            if e.code == 404:
                return None
        except Exception:  # noqa: BLE001
            pass
    else:
        return None
    f.columns = [c.strip().lower() for c in f.columns]
    f["t"] = pd.to_datetime(f["timestamp"], utc=True, format="mixed")
    f["h"] = f["t"].dt.floor("1h")
    out = {}
    for k in KS:
        b = f[f["percentage"] == -k].set_index("t")["notional"]
        a = f[f["percentage"] == k].set_index("t")["notional"]
        j = pd.concat([b.rename("bid"), a.rename("ask")], axis=1).dropna()
        j["imb"] = (j["bid"] - j["ask"]) / (j["bid"] + j["ask"])
        g = j.groupby(j.index.floor("1h")).mean()
        out[f"bid_{k}"], out[f"ask_{k}"], out[f"imb_{k}"] = g["bid"], g["ask"], g["imb"]
    return pd.DataFrame(out)


def main(root: str, start: str, end: str) -> None:
    d0, d1 = date.fromisoformat(start), date.fromisoformat(end)
    days = [d0 + timedelta(n) for n in range((d1 - d0).days + 1)]
    for sym in SYMS:
        with cf.ThreadPoolExecutor(16) as ex:
            parts = [p for p in ex.map(lambda d: day(sym, d), days) if p is not None and len(p)]
        if not parts:
            print(sym, "no data"); continue
        df = pd.concat(parts).sort_index()
        df = df[~df.index.duplicated()]
        out = Path(root) / "crypto" / sym / "bookdepth"
        out.mkdir(parents=True, exist_ok=True)
        for m, g in df.groupby(df.index.strftime("%Y-%m")):
            g.round(5).to_csv(out / f"{m}.csv.gz", index_label="hour")
        print(sym, len(df), "hours", df.index[0], "->", df.index[-1], flush=True)


if __name__ == "__main__":
    main(*sys.argv[1:4])
