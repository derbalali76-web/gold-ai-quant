# trend-trail-0.1 — let the profit run when the rise is strong (owner 2026-12-08)

Written before the run. Owner: «لا اريد ان يبيع دائما ب 15 للذهب و0.65 للعملات — ان كان الاتجاه صاعدا قويا يتريث».
Base: trend-tranches-0.1, 2 parts (UP-2), same data, touches, filter and exit on turn.
- FIXED: sell everything at +0.65 % (gold +15 USD) over the average cost (trend-tranches-0.1).
- TRAIL-STRONG: when the target is reached and the market is STRONG UP (daily close > 20-day mean > 50-day mean),
  do not sell: keep a floor at the target and sell when an H1 close falls 1.5 % (gold 25 USD) under the highest high
  since the target, or the market stops being STRONG UP (then at the next H1 open, never under the floor), or on turn.
  When the market is only UP (not STRONG), sell at the target as FIXED.
- TRAIL-ALL: the same trail after every target, strong or not.
Reported per asset, development (< 2026-06-01) and holdout: return %, buy-and-hold %, max drawdown, sells, wins %,
mean gain of a winning sale %. BETTER = higher return than FIXED in both periods on most assets.
