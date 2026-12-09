# one-view-days-0.1 — the single forecast on the WEEK and MONTH frames (owner 2026-12-09 «نعم»)

Written before the run. Mirror of one-view-0.1 for the app's WEEK / MONTH levels (goldquant.outlook.horizon_levels on
daily bars, here built from H1 bars, close 00:00 UTC). Every day from 2024-12-01, XAU BTC ETH SOL. Daily levels carry
one timeframe (D1), so STRONG here = tests ≥ 3. S = nearest strong support zone below the close, R = nearest strong
resistance above; distances in ATR20(daily). FORECAST = DOWN-first if dS < dR, else UP (|dS−dR| < 0.25: the daily
market D50 decides, DOWN market → DOWN). Window: WEEK 7 days, MONTH 30 days, on H1 bars after the close.
  reach    = the forecast level (DOWN: S.top, UP: R.bottom) touched inside the window
  accuracy = the forecast level touched before the other one (neither = dropped)
  bounce   = once touched, the price goes back by k·ATR(daily) (WEEK k = 1, MONTH k = 2) before the zone is broken by
             0.5 ATR (DOWN: S.bottom − 0.5 ATR; UP: R.top + 0.5 ATR), inside the remaining window; neither = dropped
Reported per frame × forecast, per asset: n, reach %, accuracy %, bounce %, development (< 2026-06-01) and holdout.
Decision (set now): a frame is shown with these tested numbers; if its holdout accuracy < 55 %, it is reported to the
owner before it is shown.
