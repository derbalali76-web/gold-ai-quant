#!/usr/bin/env python3
"""behavior-0.1 (PREREG.md)."""
import json, os, sys
from pathlib import Path
import numpy as np, pandas as pd
ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "backend"))
from goldquant import crypto_store as CS  # noqa: E402
START, SPLIT = pd.Timestamp("2023-01-01", tz="UTC"), pd.Timestamp("2025-06-01", tz="UTC")
SYM = {"BTC": "BTCUSDT", "ETH": "ETHUSDT", "SOL": "SOLUSDT", "XRP": "XRPUSDT", "BNB": "BNBUSDT", "DOGE": "DOGEUSDT"}
ASSETS = os.environ.get("ASSETS", "XAU,BTC,ETH,SOL,XRP,BNB,DOGE").split(",")


def load(a):
    if a == "XAU":
        base = ROOT / "market_data" / "bars" / "Dukascopy" / "XAUUSD" / "H1"
        df = pd.concat(pd.read_csv(f, index_col=0, parse_dates=True) for f in sorted(base.glob("*.csv.gz")))
        df.index = pd.to_datetime(df.index, utc=True); df = df[~df.index.duplicated(keep="last")].sort_index()
        df["volume"] = np.nan; df["taker_buy_volume"] = np.nan
    else:
        df = CS.load_bars(ROOT / "market_data", SYM[a], "1h")
        if df.empty:
            return None
    return df[df.index >= START - pd.Timedelta(days=30)][["open", "high", "low", "close", "volume", "taker_buy_volume"]]


def race(H, L, C, A, k, n=24):
    c, a = C[k], A[k]
    for j in range(k + 1, min(k + 1 + n, len(C))):
        up, dn = H[j] >= c + a, L[j] <= c - a
        if up or dn:
            return None if (up and dn) else (1 if up else -1)
    return None


def events(a, df):
    O, H, L, C, V, TB = (df[c].to_numpy(dtype=float) for c in ("open", "high", "low", "close", "volume", "taker_buy_volume"))
    tr = np.maximum(H - L, np.maximum(abs(H - np.roll(C, 1)), abs(L - np.roll(C, 1))))
    A = pd.Series(tr).rolling(14).mean().shift(1).to_numpy()
    hh = pd.Series(H).rolling(48).max().shift(1).to_numpy(); ll = pd.Series(L).rolling(48).min().shift(1).to_numpy()
    vmed = pd.Series(V).rolling(20).median().shift(1).to_numpy()
    tb12 = pd.Series(TB).rolling(12).sum().to_numpy() / pd.Series(V).rolling(12).sum().to_numpy()
    idx = df.index
    rows = []
    for k in range(60, len(C) - 25):
        if idx[k] < START or not A[k] > 0:
            continue
        o = race(H, L, C, A, k)
        if o is None:
            continue
        r = {"a": a, "t": idx[k], "o": o, "ev": []}
        rng = H[k] - L[k]
        if H[k] > hh[k] and C[k] < hh[k] and rng > 0 and (H[k] - max(O[k], C[k])) >= 0.5 * rng:
            r["ev"].append(("TRAP", -1))
        if L[k] < ll[k] and C[k] > ll[k] and rng > 0 and (min(O[k], C[k]) - L[k]) >= 0.5 * rng:
            r["ev"].append(("TRAP", 1))
        if rng >= 3 * A[k] and (a == "XAU" or (vmed[k] > 0 and V[k] >= 3 * vmed[k])):
            r["ev"].append(("FOMO", 1 if C[k] > O[k] else -1))          # push direction
        if a != "XAU" and not np.isnan(tb12[k]):
            mv = C[k] - C[k - 12]
            if mv >= A[k] and tb12[k] < 0.47:
                r["ev"].append(("DIST", -1))
            if mv <= -A[k] and tb12[k] > 0.53:
                r["ev"].append(("DIST", 1))
        t = idx[k]
        if t.weekday() == 4 and t.day <= 7 and t.hour in (12, 13) and t.minute == 0:
            r["ev"].append(("NFP", 1 if C[k] > O[k] else -1))
        rows.append(r)
    return rows


def main():
    rows = []
    for a in ASSETS:
        df = load(a)
        if df is None:
            print(a, "no data", flush=True); continue
        rows += events(a, df); print(a, len(rows), flush=True)
    rep = {"baseline_race_up_share": {}}
    for part in ("dev", "hold"):
        R = [r for r in rows if (r["t"] < SPLIT) == (part == "dev")]
        rep["baseline_race_up_share"][part] = round(100 * np.mean([r["o"] == 1 for r in R]), 1) if R else None
        for p in ("TRAP", "FOMO", "DIST", "NFP"):
            ev = [(r, s) for r in R for (q, s) in r["ev"] if q == p]
            # predicted side: TRAP / DIST say the move goes AGAINST the push (s already = expected direction for them)
            if p in ("TRAP", "DIST"):
                hit = [r["o"] == s for r, s in ev]
                lab = "predicted"
            else:
                hit = [r["o"] == -s for r, s in ev]   # reversal share (continuation = 100 − it)
                lab = "reversal"
            per = {}
            for a in ASSETS:
                h = [x for (r, s), x in zip(ev, hit) if r["a"] == a]
                per[a] = [len(h), round(100 * np.mean(h), 1) if h else None]
            rep.setdefault(p, {})[part] = {"n": len(hit), lab: round(100 * np.mean(hit), 1) if hit else None, "by_asset": per}
    (Path(__file__).parent / "report.json").write_text(json.dumps(rep, indent=1) + "\n")
    print(json.dumps(rep), flush=True)


if __name__ == "__main__":
    main()
