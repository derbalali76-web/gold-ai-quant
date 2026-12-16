# exits-0.3 — written before any result (owner 2026-12-16 «نعم»: a % drawdown filter on top of the 24 h exit)

Same samples, entries and exits as exits-0.2 (T24 = the live rule our-trades-0.5), all 7 assets.
New: a trade that has not reached its target is closed the first hour whose low is P % under its entry, at
min(entry × (1 − P %), open); otherwise the 24 open-market-hour exit as before. P ∈ {1, 1.5, 2, 3}, same % for gold.
Adopt the P with the highest total net only if its total net ≥ T24's AND its total max drawdown < T24's;
otherwise T24 alone stays, and the report says so.

## Result (CI run 49712117527, 2026-12-16)
Totals (net %, max drawdown): T24 −253 / 847; +P1 −850 / 863; +P1.5 −471 / 501; +P2 −346 / 441; +P3 −246 / 528.
Only P = 3 % passes the bar (net −246 ≥ −253 and drawdown 528 < 847): ADOPTED. Smaller P cut trades that would have
recovered (P1 worst). Still negative in total; positive on XAU (+45) and ETH (+65), near zero on SOL (−3).
