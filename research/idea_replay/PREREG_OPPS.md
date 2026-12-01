# opps-0.1 — six "outside the box" opportunity types  (pre-registered 2026-12-01, before running anything)

Owner: «اريد ان يعطي التطبيق فرص للتداول … خارج الصندوق … نفذ كل شيء». Owner's method: spot buy, sell at +0.65 %
(gold +15 USD ≈ +0.41 % at today's price, so gold uses +0.41 % across history), no stop-loss, fees 0.15 % crypto /
2 USD gold (≈0.055 %) per round trip.

## Common scoring (S1–S4, S6)
Entry = open of the bar after the signal bar. Path = H1 bars (S2: M15 bars for the first 24 h, then H1).
QUICK WIN = high reaches entry × (1 + target) within 24 h.
NET per trade (%): target reached within 168 h → target − fee; otherwise mark-to-market at the 168th hour close − fee.
STUCK = not reached within 168 h. Also reported: worst drawdown before exit (median, 90th pct).
BASELINE = every 4th hour of the same asset and period (same scoring).
Dev = before 2025-01-01, holdout = 2025-01-01 → end of data. Signals closer than 24 h to a previous one of the same
asset are dropped (one trade per episode).
VERDICT per study: USEFUL when, in BOTH dev and holdout, quick-win rate ≥ baseline + 8 points AND mean net > baseline mean
net, with holdout n ≥ 60 (S3: ≥ 30). Otherwise NOT_USEFUL (or INSUFFICIENT when holdout n is below the bar).

## Signals (fixed now; nothing else will be tried)
S1 FLUSH (BTC, ETH, SOL, H1): bar return ≤ −3 × stdev of the previous 168 hourly returns AND volume ≥ 3 × median volume of
   the previous 168 bars.
S2 BTC LEADS (ETH, SOL, M15): BTC 15-min return ≥ +1.0 % while the alt's same-bar return ≤ 0.4 × BTC's.
S3 PAXG WEEKEND → GOLD MONDAY (XAU): w = PAXG return from Friday 21:00 UTC to Sunday 22:00 UTC; g = gold Monday first-hour
   open vs Friday last close. Signal: w ≥ +0.5 % and g ≤ 0.5 × w → buy gold at the Monday first-hour open (entry = that
   open, not the next bar). Also reported (no verdict): correlation of w with g and with gold's Monday close.
S4 CROWDED SHORTS (BTC, ETH, SOL): latest funding ≤ −0.005 % AND close ≤ 0.95 × close 72 h earlier.
S6 GOLD HOUR OF DAY (XAU): every bar, grouped by its UTC hour; an hour is USEFUL by the rule above with n ≥ 200 holdout
   (24 hours compared, so both periods must pass).

## S5 LADDER vs SINGLE (money management, all four assets)
On the baseline entries: SINGLE = 1 unit at p. LADDER = 4 × ¼ unit at p, p×0.99, p×0.98, p×0.97 (limit buys valid 168 h);
each filled part sells at its own +target. Over 168 h report per unit: mean net %, share of capital still stuck at 168 h,
mean number of parts filled. No verdict threshold: it is reported as a trade-off.
