# exits-0.4 — written before any result (owner 2026-12-16 «نعم»: the 24 h / % exits for «بيع ثم إعادة شراء»)

Holder side, mirror of exits-0.2/0.3. Samples every 4 h from 2024-12-01 (account_rules.at). Plan at t: nearer level
(gap 0.65 % / 15 $) is a resistance R → «sell at R» (fills when a later hour's high touches R.zone_low before the next
sample, sold at max(R.zone_low, open)). One open sale per price (as the buy side). Buy back as ledger/oursells.py:
target sold − 0.65 % (gold − 15 $), trail, never above the target.
Variants: BASE (no exit, the live our-sells-0.1), T24 (bought back at the close after 24 open-market hours without the
target), T24+P2 / P3 / P4 (bought back at max(sold × (1 + P %), open) the first hour whose high is P % above the sale).
Adopt the variant with the highest total net only if its total net > BASE's and its total max drawdown < BASE's;
otherwise BASE stays and the report says so.

## Result (CI run 49723779495, 2026-12-16)
Totals (net %, max drawdown): BASE +3159 / 1532; T24 +720 / 199; +P2 +354 / 113; +P3 +539 / 90; +P4 +604 / 106.
No exit variant beats BASE's net, so by the bar BASE STAYS (our-sells-0.1, no exit). The exits cut the drawdown 8–17×
but give back most of the gain: sales above resistance usually come back down if one waits. The risk stays: BASE's
worst run was −1532 % (summed per trade) before it recovered.
