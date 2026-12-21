# gold-alts-0.1 — pre-registered before running (owner 2026-12-21 «نعم ابدا الدراسة … اريد نجاحا ايضا في العملات البديلة»)
Same plans and period as exits-0.3 … entry-0.2, data split in half by time (each half starts empty).
Part A — GOLD (confirmatory, no selection): record 1.0 exactly (+15 $ then the trail, exit at −5 % or 48 open-market
  hours) on XAU alone. PASS if the net is > 0 in the first half AND in the second half.
Part B — VOLATILE ALTS (SOL, XRP, DOGE, BNB together): the fixed +0.65 % / −5 % ignores how much each coin moves, so the
  target and the stop are scaled to the coin's own hourly ATR(14) at entry (the trail after the target is kept,
  0.4 % under the high, never under the target; time limit 48 h):
    target a × ATR, a ∈ {1, 2, 3};  stop b × ATR under entry, b ∈ {3, 6, 10}   → 9 candidates; CURRENT reported.
  Selection (FIRST half only): drop net <= 0; highest net; ties → lower drawdown.
  Verification (SECOND half): net > 0 AND net > CURRENT AND positive on >= 3 of the 4 coins AND >= 300 trades.
  Otherwise «no rule passes» for the alts.
Nothing changes in the app or the record without the owner's approval. Only the result is appended to this file.

## Result (CI run 50779672921, 2026-12-21)
Part A — gold, record 1.0: first half +44.7 (win 83.1 %, 349 trades), second half −3.2 (win 85.1 %, 706 trades) → FAILS
(not positive in both halves). Full +41.5, drawdown 53.3.
Part B — alts: selected A1+B6 (first half +98.4); second half −464.4, 0 of 4 coins positive → FAILS. Every ATR candidate
is negative in the second half; CURRENT full −326.6. Verdict: no rule passes for the alts; record 1.0 stays.
