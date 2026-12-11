# redecide-0.1 — re-decide WEEK / MONTH at once when the other level breaks? (owner 2026-12-11)

Written before the run. Live rule (since 2026-12-11): WEEK / MONTH decided once a day at the daily close. Proposal:
also decide again at the moment the forecast's OTHER level is touched (the forecast failed), instead of waiting for
the next daily close.
Samples: every day 2024-12 → end, XAU BTC ETH SOL, levels as in grades-0.1 / trend-vs-near (horizon_levels on the
daily bars up to the previous close, gap 0.5 daily ATR, both levels required), outcome = which level is touched first
within 7 d (WEEK) / 30 d (MONTH), H1 bars.
For every daily forecast whose OTHER level is touched first (a failed forecast), at the first H1 bar that touches it
(t_b) a new forecast is made with the same levels method (daily history up to the previous close, price = the close
of that H1 bar) and scored from t_b. Compared with: the next daily forecast that the live rule would make (next daily
close after t_b), on the same events.
Decision (set now), per frame: adopt «re-decide on break» if the break forecasts' accuracy is ≥ the next-day forecasts'
accuracy − 1 point, in DEV and in HOLDOUT (split 2026-06-01), with ≥ 100 break forecasts in all.
