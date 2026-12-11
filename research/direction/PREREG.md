# direction-0.1 — can the app predict the DIRECTION of the price, not just the nearer level? (owner 2026-12-11)

Written before the run. Owner: «اريد تطبيقا يتنبا بالاتجاه والسعر لا ان يختار اقرب مستوى ويرجحه».

Question per frame: will the close be HIGHER or LOWER than now after HOURS = 24 h, WEEK = 7 days, MONTH = 30 days?
Samples: HOURS every 4 h, WEEK / MONTH every day; XAU BTC ETH SOL; point-in-time features only (bars closed before t).
Features: the asset's returns over several look-backs, price vs its 20/50/200 moving averages, RSI 14, ATR %, distance
to the 20 / 60-period high and low, the same for Bitcoin (for every asset), the asset as a dummy.
Periods: TRAIN up to 2024-11-30; DEV 2024-12-01 → 2026-05-31; HOLDOUT 2026-06-01 → end. Two models, chosen before:
logistic regression and gradient-boosted trees; the one with the better DEV accuracy is the candidate (refit on TRAIN
only; DEV / HOLDOUT never used for fitting).
Baselines: «always up» and «momentum» (the sign of the last look-back return of the same length as the frame).
Decision (set now), per frame: the candidate is a usable predictor only if its accuracy is ≥ 55 % in DEV AND in HOLDOUT
and it beats the better baseline by ≥ 3 points in both. Also reported: accuracy when the model is confident (p ≥ 0.6),
and how often that happens. MONTH samples overlap heavily (≈ 6 independent months in the holdout): reported with that
warning.
