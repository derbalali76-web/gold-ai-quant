# exits-0.1 — written before any result (owner 2026-12-14 «نعم»: «الصفقات العالقة في سولانا كبيرة»)

Question: «صفقاتنا» (our-trades-0.3.1: buy, sell after +0.65 % / gold +15 $ with the trail, NO stop) left SOL with
12 open trades at −49 % together. Do any of three exits make the account better?

Samples: every 4 h from 2024-12-01 (account_rules.at, the app's levels). The plan at t, as the app's view:
nearer level (gap 0.65 % / 15 $, as grades-0.1). Nearer = support → «اشترِ عند S» (fills if a later hour's low
touches S.zone_high before the next sample); nearer = resistance → «اشترِ الآن» at the price of t.
One trade per price (0.3.1). Same exits as the ledger: target, trail, never under the target. Fees as ourtrades.FEE.

Variants
- BASE  : as above, no stop.
- A     : stop at the forecast's other level — «اشترِ الآن» at S.zone_low; «اشترِ عند S» at the next support's
          zone_low (none: S.zone_low − 1 ATR h1). Sold at min(stop, open) the first hour whose low touches it.
- B     : at most 2 open trades per asset.
- C     : no new trade while an open trade of the asset closed an hour at −0.65 % (gold −15 $) or worse.
- A+B, A+C.

Score per variant, per asset: net % = realized + open marked at the last close; max drawdown of the running net
(marked hourly); count.
Adopt the best variant only if, versus BASE: total net is higher, net is higher in ≥ 5 of 7 assets
(XAU BTC ETH SOL XRP BNB DOGE), and the total max drawdown is not worse. Otherwise BASE stays and the report says so.

## Result (CI run 49290904030, 2026-12-14)
VERDICT A+C (stop at the other level + no new trade while one of the asset is −0.65 % or worse): better than BASE in
7 of 7 assets, total net −137 % vs −7374 %, max drawdown 349 vs 11571. Still negative in total: positive on XAU
(+15) and ETH (+29), near zero on SOL / DOGE, negative on BTC, XRP, BNB. BASE's 96 % wins hide its open losses.
