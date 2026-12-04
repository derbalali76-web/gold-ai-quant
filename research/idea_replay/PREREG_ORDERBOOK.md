# orderbook-0.1 — does the order book at a support touch tell whether it bounces?  (pre-registered 2026-12-04, before the data was joined)

Owner: «اريد … خوارزميات صناع السوق» → test order-flow data before showing it.

DATA. Touch events of support-0.1 (support_samples_*.json: asset, touch hour t, outcome BOUNCE / BREAK / NEITHER, strength)
for BTC, ETH, SOL. Order book = Binance USDⓈ-M futures `bookDepth` archive, aggregated per hour (backend/tools/bookdepth.py).
Feature read from the hour BEFORE the touch hour (no look-ahead):
  imb_1 = (bids − asks) / (bids + asks) of the resting notional within ±1 % of the price;  imb_2 the same within ±2 %;
  wall  = bid_1 / median(bid_1 of the previous 168 hours).
Split as support-0.1: dev = touches before 2026-06-01, holdout = after.

PRIMARY. BID side = imb_1 ≥ +0.10; ASK side = imb_1 ≤ −0.10. Bounce rate = BOUNCE / all.
USEFUL if bounce(BID) − bounce(ASK) ≥ 8 points in BOTH dev and holdout, with holdout n ≥ 60 on each side.
NOT_USEFUL if the holdout difference is < 4 points or has the wrong sign; otherwise UNCLEAR / INSUFFICIENT.
SECONDARY (reported, same rule, no decision on its own): imb_2 with the same cut-offs; wall ≥ 1.5 vs wall ≤ 0.8;
and BID vs ASK within STRONG supports only.
Nothing else will be tried in this round.
