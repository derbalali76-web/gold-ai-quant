# trend-vs-near-0.1 — which forecast should the whole app show: the nearer level or the trend? (owner 2026-12-10)

Written before the run. Owner: the «الاتجاه الحالي» strip said «هبوط نحو 3500» while «ماذا أفعل؟» said «اشترِ الآن،
صعود إلى 3870». One story must be shown; this picks it.

Same samples as level-strength (every 4 h HOURS / every day WEEK & MONTH, 2024-12 → 2026-12, XAU BTC ETH SOL, point-in-
time). S / R = the nearest support / resistance of ANY strength beyond the minimum gap (HOURS 15 USD gold / 0.65 %;
WEEK / MONTH 0.5 ATR(daily)); both must exist. Outcome: which of S.top / R.bottom is touched first (HOURS 48 H1 bars,
WEEK 7 d, MONTH 30 d); neither = dropped.
  NEAR  = the nearer of S / R in ATR (today's rule; tie < 0.25 ATR → the daily market)
  TREND = the app's own trend: HOURS goldquant.trend.market_trend on M15 / M30 / H1 / H4 frame_features; WEEK / MONTH
          goldquant.outlook.daily_trend_block. UP → R, DOWN → S, SIDEWAYS → NEAR.
Reported per frame: accuracy of NEAR, of TREND, and on the cases where they disagree (who was right), development /
holdout / all; per asset. Decision (set now): the app shows the rule with the higher all-period accuracy on the
disagreeing cases if the gap is ≥ 3 points and it also holds in the holdout; otherwise NEAR stays and the strip is
changed to show NEAR's forecast.
