# fast-filter-0.1 — catch hours-frame opportunities without the long falls (owner 2026-12-09)

Written before the run. Owner: «لا اريد ان يكون التطبيق مملا — اريد ان يلتقط الفرص في فريم الساعات». The daily filter
(close > 50-day mean, rising) blocked everything for weeks. Same method as trend-trail-0.1 (TRAIL-ALL, 2 parts,
strong-support touches, no stop, sell all on turn), only the MARKET filter changes:
- D50: daily close > 50-day mean, mean higher than 10 days before (today's app).
- D20: daily close > 20-day mean, mean higher than 5 days before.
- H4-50: 4-hour close > 50-bar mean (≈ 8 days), mean higher than 12 bars before.
- H1-100: hourly close > 100-bar mean (≈ 4 days), mean higher than 24 bars before.
- H1-50: hourly close > 50-bar mean (≈ 2 days), mean higher than 12 bars before.
A verdict applies from the next bar of its own frame. Reported per asset, development / holdout: trades per week,
return %, buy-and-hold %, max drawdown, wins %, turn exits. A FASTER filter is ACCEPTED when it trades clearly more
(≥ 2× D50) and its return is not lower than D50's by more than 5 points in either period on most assets.
