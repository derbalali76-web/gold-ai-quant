# support-scalp-0.1 — daily scalps at strong supports (owner 2026-12-08)

Written before the run. Owner: «اريد الشراء قرب الدعم اذا كان قويا وعند الارتداد ابيع — اريد اقتناص صفقات سكالبينغ يومية».
Earlier: support-0.1 found strong supports bounce ~60 % / break ~30 % with a blind limit buy at the zone top.

Replay every 4 h from 2024-12-01 (XAU BTC ETH SOL; levels = backend levels.compute_levels point-in-time, as
support-0.1). At each sample, the nearest support zone below the price is armed for the next 4 H1 bars if it is
STRONG (tests ≥ 3 and ≥ 2 timeframes; VERY = tests ≥ 5 and ≥ 3 timeframes). One trade at a time per asset, 1000 USD,
fees as ledger/portfolio.py. Exits checked on H1 bars after entry; a bar touching stop and target = stop.

ENTRY
- TOUCH: limit buy at the zone top when a bar's low reaches it (bar opened above the zone top).
- CONFIRM: after a touch, buy at the CLOSE of the first H1 bar (within 3 bars) that closes back above the zone top
  with close > open (a rejection), stop below that bar's... see STOP.
STOP: zone low − 0.25 × ATR(H1) (TIGHT) or − 0.5 × ATR (WIDE, as support-0.1). Never wider than 1.5 % (25 USD gold).
TARGET: OWNER (+0.65 %, gold +15 USD) or R1 (target distance = stop distance) or R15 (1.5 × stop distance).
TIME: sell at the close 12 H1 bars after entry if neither came.

Reported per asset and together, development (< 2026-06-01) and holdout (≥): trades, trades per week, win rate,
mean net % per trade, account return %, max drawdown. WORKS (for an asset) = mean net per trade > 0 and return > 0 in
BOTH periods with ≥ 30 holdout trades. A past result is not a promise; zones without the strength model.
