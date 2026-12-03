# grid-0.1 + strength-0.1  (pre-registered 2026-12-03, before running)

Owner: «اريد اصطياد التذبذبات … لكن التطبيق لا يقول ان الهبوط قوي او لا … نعم».
Data: Binance H1 bars BTC, ETH, SOL. Dev = 2021-01-01 → 2024-12-31, holdout = 2025-01-01 → end. Fees 0.075 % per side.

## strength-0.1 — a 3-level label for the current fall (known at each UTC day's close, used the whole next day)
D = daily closes (from H1). MA50 = 50-day mean; slope = MA50 today − MA50 10 days ago; z7 = 7-day log return / (stdev of the
previous 60 daily log returns × √7).
  STRONG = close < MA50 AND slope < 0 AND z7 ≤ −1
  MEDIUM = not STRONG AND (z7 ≤ −1 OR (close < MA50 AND slope < 0))
  MILD   = the rest
Test: every 4th hour, the owner's trade (buy at the bar open, sell at +0.65 %, 168 h max, else mark-to-market; fees in).
USEFUL if, in BOTH periods (3 assets pooled): stuck rate (target not reached in 168 h) of STRONG ≥ MILD + 5 points AND
mean net of STRONG < mean net of MILD.

## grid-0.1 — volatility grid, 1000 USD per asset = 10 lots of 100
s = max(0.65 %, ATR14(H1) / price) known at the bar (ATR = mean true range of the previous 14 bars).
No lot held → buy one lot at the bar open. Otherwise the next buy is at (lowest held buy price) × (1 − s) if fewer than
10 lots are held; it fills when the bar's low reaches it (at min(open, level)). Every lot sells at its own buy × 1.0065
when a LATER bar's high reaches it. Sells are processed before buys in a bar.
Variants:  A = plain;  B = no new buy while the label is STRONG (held lots still sell);
           C = B, and on the first hour a day is STRONG every held lot is sold at that bar's open.
Each period starts flat with 1000 USD. Reported per asset and pooled: return % (realised + held lots at the period's last
close), max drawdown of the equity, round trips, mean lots held, share of hours with ≥ 8 lots, and buy-and-hold.
VERDICT: a variant WORKS if in BOTH periods the pooled return > 0 AND pooled return / |max drawdown| ≥ buy-and-hold's.
B or C HELPS if, in BOTH periods, its max drawdown is smaller than A's and its return / |max drawdown| is higher than A's.
Nothing else will be tried in this round.
