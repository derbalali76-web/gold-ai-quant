"""The daily market state of each asset (owner 2026-12-08: the app's method — buy at strong supports only while the
daily market is UP; trend-tranches-0.1 / trend-trail-0.1 in research/). Pure standard library.

    python3 market.py fetch REPO      # once per run, before ideas.py and portfolio.py

UP     = the last CLOSED daily close is above its 50-day mean, and that mean is higher than 10 days before.
STRONG = UP and close > 20-day mean > 50-day mean (shown, not used by the rule).
A day's verdict applies from the next day 00:00 UTC (it is known at the close).
Daily closes: Binance spot (public market-data host) for the digital assets; Twelve Data XAU/USD 1day with the
TWELVEDATA_API_KEY secret for gold. studies/market_daily.json keeps up to 400 closes per asset (merged run after run,
so one failed fetch changes nothing); studies/market_state.json is what the app and the other scripts read.
"""
from __future__ import annotations

import json
import os
import sys
import urllib.request
from datetime import datetime, timedelta, timezone
from pathlib import Path
from typing import Optional

ASSETS = ("XAU", "BTC", "ETH", "SOL", "XRP", "BNB", "DOGE")
SYM = {"BTC": "BTCUSDT", "ETH": "ETHUSDT", "SOL": "SOLUSDT", "XRP": "XRPUSDT", "BNB": "BNBUSDT", "DOGE": "DOGEUSDT"}
KLINES = "https://data-api.binance.vision/api/v3/klines"
TWELVE = "https://api.twelvedata.com/time_series?symbol=XAU/USD&interval=1day&outputsize=200&timezone=UTC&order=asc"
DAILY = Path("studies") / "market_daily.json"
STATE = Path("studies") / "market_state.json"
KEEP = 400
LONG, SHORT, SLOPE = 50, 20, 10


def _get(url: str) -> object:
    with urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": "ai-quant-ledger"}), timeout=20) as r:
        return json.loads(r.read().decode("utf-8"))


def fetch(asset: str, now: datetime) -> list:
    """[[YYYY-MM-DD, close], ...] of CLOSED days, oldest first."""
    today = now.strftime("%Y-%m-%d")
    if asset == "XAU":
        key = os.environ.get("TWELVEDATA_API_KEY", "").strip()
        if not key:
            return []
        p = _get(TWELVE + "&apikey=" + key)
        vals = p.get("values") or [] if isinstance(p, dict) else []
        return [[v["datetime"][:10], float(v["close"])] for v in vals if v["datetime"][:10] < today]
    rows = _get(f"{KLINES}?symbol={SYM[asset]}&interval=1d&limit=200")
    out = []
    for k in rows:
        d = datetime.fromtimestamp(int(k[0]) / 1000, tz=timezone.utc).strftime("%Y-%m-%d")
        if d < today:
            out.append([d, float(k[4])])
    return out


def _mean(xs: list) -> float:
    return sum(xs) / len(xs)


def state_at(closes: list) -> Optional[dict]:
    """The verdict of the last close in `closes` ([[day, close], ...]); None without enough days."""
    c = [x[1] for x in closes]
    if len(c) < LONG + SLOPE:
        return None
    m50, m50_before, m20 = _mean(c[-LONG:]), _mean(c[-LONG - SLOPE:-SLOPE]), _mean(c[-SHORT:])
    up = c[-1] > m50 and m50 > m50_before
    return {"day": closes[-1][0], "close": c[-1], "ma50": round(m50, 6), "ma20": round(m20, 6), "up": up,
            "strong": up and c[-1] > m20 > m50}


def up_by_day(closes: list) -> dict:
    """{day it applies (the next day): up?} for every day with enough history."""
    out = {}
    for i in range(LONG + SLOPE, len(closes) + 1):
        s = state_at(closes[:i])
        if s:
            nxt = (datetime.strptime(s["day"], "%Y-%m-%d") + timedelta(days=1)).strftime("%Y-%m-%d")
            out[nxt] = s["up"]
    return out


def load_daily(repo: Path) -> dict:
    f = repo / DAILY
    try:
        return json.loads(f.read_text()) if f.exists() else {}
    except ValueError:
        return {}


def load_state(repo: Path) -> dict:
    f = repo / STATE
    try:
        return json.loads(f.read_text()).get("assets", {}) if f.exists() else {}
    except ValueError:
        return {}


def update(repo: str = ".", now: Optional[datetime] = None) -> dict:
    rp = Path(repo)
    now = now or datetime.now(timezone.utc)
    daily = load_daily(rp)
    for a in ASSETS:
        try:
            got = fetch(a, now)
        except Exception as e:  # noqa: BLE001 — keep what we have
            print(f"market: {a} fetch failed: {type(e).__name__}")
            got = []
        have = {d: c for d, c in daily.get(a, [])}
        have.update({d: c for d, c in got})
        daily[a] = [[d, have[d]] for d in sorted(have)][-KEEP:]
    (rp / "studies").mkdir(exist_ok=True)
    (rp / DAILY).write_text(json.dumps(daily, separators=(",", ":")) + "\n")
    st = {a: state_at(daily.get(a, [])) for a in ASSETS}
    out = {"at": now.strftime("%Y-%m-%dT%H:%M:%SZ"), "rule": "close > 50-day mean, and the mean higher than 10 days before",
           "assets": {a: s for a, s in st.items() if s}}
    (rp / STATE).write_text(json.dumps(out, indent=1) + "\n")
    return out


if __name__ == "__main__":
    if len(sys.argv) >= 2 and sys.argv[1] == "fetch":
        r = update(sys.argv[2] if len(sys.argv) > 2 else ".")
        print("market:", {a: ("UP" if s["up"] else "DOWN") for a, s in r["assets"].items()})
