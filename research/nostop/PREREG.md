# nostop-0.1 — the owner's plan without a stop loss (owner 2026-12-08, «نعم»)

Written before the run. Strong-support touches exactly as support-scalp-0.1 (TOUCH entry at the zone top, STRONG =
tests ≥ 3 and ≥ 2 timeframes, 4 h samples from 2024-12-01, XAU BTC ETH SOL, one trade at a time, 1000 USD, fees as
ledger/portfolio.py). No stop loss in any version.

EXITS (checked on each H1 bar after the entry bar)
- TARGET: +0.65 % (gold +15 USD) — whole position.
- EARLY (all versions): the high since entry reached +0.40 % (gold +8 USD) and an H1 close falls back to or below
  entry × (1 + 0.20 %) (gold entry + 4 USD) → sell at that close («صعد ثم انقلب»).
- V1: nothing else — a trade waits for one of the two.
- V2: also sell at the next H1 open when the 4 h sample's HOURS trend is DOWN and the open is no more than 1 % below
  the entry (gold 1 % too); then wait for the next strong-support touch.
- V3: as V2, but only when the daily trend is down as well: daily close < its 20-day mean and the mean lower than
  5 days before.

REPORTED per asset, development (< 2026-06-01) and holdout (≥): trades; share winning / losing (net ≤ 0) / ever stuck
(more than 24 h below the entry); stuck time mean and longest; deepest fall below an entry; trades open at the end;
for V2/V3 the share of protective sales followed by a cheaper re-buy; account return % (open trade at the last close)
vs buy-and-hold over the same period. A past result is not a promise.
