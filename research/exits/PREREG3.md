# exits-0.3 — written before any result (owner 2026-12-16 «نعم»: a % drawdown filter on top of the 24 h exit)

Same samples, entries and exits as exits-0.2 (T24 = the live rule our-trades-0.5), all 7 assets.
New: a trade that has not reached its target is closed the first hour whose low is P % under its entry, at
min(entry × (1 − P %), open); otherwise the 24 open-market-hour exit as before. P ∈ {1, 1.5, 2, 3}, same % for gold.
Adopt the P with the highest total net only if its total net ≥ T24's AND its total max drawdown < T24's;
otherwise T24 alone stays, and the report says so.
