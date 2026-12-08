# trend-tranches-0.1 — spot, capital in parts, only in a rising market (proposed 2026-12-08 to the owner)

Written before the run. Owner: «يقسم المتداول راس ماله الى نصفين او ثلاث ولا يشتري دفعة واحدة … اقترح علي افضل طريقة
تداول سبوت». Every failure so far (nostop-0.1, support-scalp-0.1) came from long falls; this rule stops buying in them.

Data and touches as nostop-0.1 (strong-support TOUCH at the zone top, 4 h samples from 2024-12-01, XAU BTC ETH SOL,
fees as ledger/portfolio.py, 1000 USD per asset).
- MARKET UP (daily, known at the day's close, applied from the next day): daily close > its 50-day mean and the mean
  higher than 10 days before. New buys only while UP.
- PARTS (N = 1, 2 or 3): part 1 = 1000/N at a strong-support touch; part k+1 at a later strong-support touch at least
  1.5 % (gold 25 USD) under the previous buy. Sell everything at +0.65 % (gold +15 USD per ounce) over the average cost.
- EXIT ON TURN: if the market is no longer UP while holding, sell everything at the next H1 open (the only loss exit).
- Variant NOFILTER: the same parts without the market filter and without the exit on turn (the owner's averaging).
Reported per asset, development (< 2026-06-01) and holdout: return %, buy-and-hold %, max drawdown, trades (sells),
wins %, exits on turn, days invested %, longest time in a position.
