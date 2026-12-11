# btc-trend-filter-0.1 — should the forecast follow the market and Bitcoin when they agree against it? (owner 2026-12-11)

Written before the run. Owner: SOL fell with everything, yet the WEEK card said «⬆ صعود نحو 63.28 · احتفظ» — the rule
(nearest level, VIEW-1.1) ignores the market's trend and Bitcoin's.

Same samples and outcome as trend-vs-near-0.1 (every 4 h HOURS / every day WEEK & MONTH, 2024-12 → 2026-12, XAU BTC ETH
SOL, point-in-time; S / R = nearest support / resistance of any strength beyond the gap; which is touched first; neither
dropped). For each sample: NEAR (today's rule), the asset's own trend for that frame (as in trend-vs-near), and for
ETH / SOL Bitcoin's trend for the same frame at the same moment.

Candidate FILTER: when NEAR points against the asset's own trend (NEAR → R while the trend is DOWN, or NEAR → S while it
is UP) AND — for ETH / SOL — Bitcoin's trend for that frame is the same as the asset's, the forecast follows the trend
instead. Gold and Bitcoin itself: own trend only.

Decision (set now), per frame: FILTER is adopted for that frame only if, on the cases it changes, it is right on ≥ 55 %
in the development period AND in the holdout, with ≥ 100 changed cases in all, and the frame's overall accuracy does
not fall. Otherwise NEAR stays for that frame. Also reported, without deciding anything: the same with the asset's own
trend only (no Bitcoin condition), and per asset.
