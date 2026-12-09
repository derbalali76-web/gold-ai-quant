# range-edges-0.1 — use the 4 h price range (≈ 80 % right) for buy/sell opportunities (owner 2026-12-09)

Written before the run. Owner: «استعن بنجاح توقع الفريم الساعي لان نسبة نجاحه مرتفعة». The 4 h range (models/
range_models.json, range-har-0.1.0) holds the close 4 h later about 80 % of the time; it never gives a direction.
Question: are its EDGES good places to buy (low edge) and to sell-then-buy-back (high edge)?
NOTE: the range models were fitted on this same history (trained until 2026-12-05): results are in-sample, an upper
bound.
Every 4 h (hour % 4 == 0) from 2024-12-01, XAU BTC ETH SOL: range [L, H] from the last closed H1 bar. Within the next 4
H1 bars, the first touch of an edge (bar opening inside the range) opens a signal:
- BUY at L: target = the middle (L + H) / 2 (MID) or +0.65 % / gold +15 USD (OWNER); cancel = L − (H − L) / 4.
- SELL at H (sell-then-buy-back): buy back at the middle (MID) or −0.65 % / −15 USD (OWNER); cancel = H + (H − L) / 4.
Resolved on later H1 bars within 24 bars (a bar touching both = cancel), else closed at the 24th bar's close.
Variant +SUP / +RES: only when a strong support (resistance) zone top (bottom) is within 0.3 ATR of the edge.
Reported dev (< 2026-06-01) / holdout: signals per week per asset, success % (target first), mean net % after fees.
