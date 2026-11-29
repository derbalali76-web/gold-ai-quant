# gate-0.1 — can «اشترِ الآن» be made to mean "likely to reach the target"?  (pre-registered 2026-11-29, before running)

Owner request: when the app says BUY_NOW the price should mostly go up to the sell target; show it less, but honestly.

DATA: the BUY_NOW samples in samples.jsonl.gz (mode cash), 2024-12 → 2026-11. Dev = before 2026-06-01, holdout = after.
WIN (per sample): from the entry price p at the issue hour, within 12 H1 bars the high reaches the target (crypto p×1.0065, XAU p+15)
BEFORE the low drops to p×0.990 (crypto) / p−30 (XAU). Same bar touching both = LOSS (conservative). Neither within 12 bars = NOT WIN.
BASELINE: all BUY_NOW samples' win rate, per period.
GATE CANDIDATES (fixed now, nothing else will be tried):
  G0  none
  G1  crypto only: buyer pressure 4h >= 0.5   (the shipped TB rule)
  G2  crypto only: buyer pressure 4h >= 0.55
  G3  G1 and the nearest resistance is at least 1.5 x the target distance away (room to run)   [needs levels]
THRESHOLD: a gate "delivers" only if the HOLDOUT win rate of the samples it lets through is >= 70 % with >= 100 samples in the holdout.
Dev decides nothing except that the same gate is then judged once on the holdout. Report rate, n and a 95 % Wilson interval.
If nothing delivers: say so, and the app says what it can honestly say (a measured rate, not a promise).
