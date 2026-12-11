# grades-0.1 — when is the forecast stronger or weaker? (owner 2026-12-11)

Written before the run. Same samples, levels and outcome as trend-vs-near-0.1 (HOURS every 4 h, WEEK / MONTH every
day, XAU BTC ETH SOL, point-in-time, both levels required, which is touched first; neither dropped). Forecast = NEAR.
Conditions fixed now (each also with its opposite):
  C1 CLEAR    — the other level is ≥ 2× farther than the forecast's level (in ATR)
  C2 STRONG   — the forecast's level is STRONG (level_strength of the ledger: hours tests≥3 & ≥2 timeframes; days tests≥3)
  C3 AGAINST  — the forecast goes against the frame's trend (the trend-vs-near finding: 68 % on WEEK / MONTH)
  C4 BTC      — (ETH / SOL) Bitcoin's frame trend is the same as the asset's
  C5 CALM     — the daily ATR(20) is under its own 120-day median
Candidates: each condition and its opposite, and every pair of them (AND), per frame.
GRADE A: the candidate with the highest DEV accuracy among those with ≥ 150 DEV samples and DEV accuracy ≥ 70 %;
         adopted if the HOLDOUT confirms ≥ 67 % with ≥ 75 samples.
GRADE C: the candidate with the lowest DEV accuracy among those with ≥ 150 DEV samples and DEV accuracy ≤ 52 %;
         adopted if the HOLDOUT confirms ≤ 55 % with ≥ 75 samples. Everything else = B.
DEV / HOLDOUT = the split of trend-vs-near (account_rules SPLIT). Many candidates are tried on DEV: only the holdout counts.
