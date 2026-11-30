"""PAXG (Pax Gold, one token = one fine troy ounce held in London vaults) on Kraken: a second, independent cross-check.

2026-11-30: xaus.com quoted gold ~0.7 % above Twelve Data while the owner's broker agreed with Twelve Data, and the
single cross-check blocked all gold analysis for days. PAXG trades within a fraction of a percent of spot, so it is
only a loose check ([live.PAXG_TOLERANCE]). Free public endpoint, no key.
"""
from __future__ import annotations

import json
from typing import Optional

from .base import ProviderMeta, Quote, utcnow
from .http import HttpClient, HttpError, RateLimiter

URL = "https://api.kraken.com/0/public/Ticker"


def parse_kraken(text: str, fetched_at) -> Quote:
    o = json.loads(text)
    if o.get("error"):
        raise ValueError(";".join(o["error"]))
    t = next(iter(o["result"].values()))
    bid, ask = float(t["b"][0]), float(t["a"][0])
    return Quote(price=round((bid + ask) / 2, 2), observed_at=fetched_at, fetched_at=fetched_at, provider="kraken:PAXG")


class PaxgSpot:
    meta = ProviderMeta(name="kraken:PAXG", license_note="Kraken public market data", cost="FREE",
                        update_interval_seconds=5, timezone="UTC", spot_or_proxy="PROXY", requires_key=False,
                        verified=False, limits_note="cross-check only")

    def __init__(self, http: HttpClient | None = None, clock=utcnow):
        self.http = http or HttpClient(limiter=RateLimiter(calls=30, period=60.0), retries=1)
        self.clock = clock
        self.last_error: Optional[str] = None

    def quote(self) -> Optional[Quote]:
        try:
            r = self.http.get(URL, {"pair": "PAXGUSD"})
            return parse_kraken(r.text, self.clock())
        except (HttpError, ValueError, KeyError, StopIteration, json.JSONDecodeError) as exc:
            self.last_error = str(exc)
            return None
