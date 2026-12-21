# exits-0.8 — pre-registered before running (owner 2026-12-21 «نعم» to «a balanced target and stop, judged on net»)
Why: record 1.0 (target +0.65 % / gold +15 $, exit at −5 % or 48 open-market hours) wins about 84 % of closed trades but
its net is negative (a win ≈ +0.65 %, a loss up to −5 %; it needs > 89 % wins to break even).
Question: which target × stop × time limit gives a POSITIVE net, in both halves of the data?
Candidates (buys, the same entries as exits-0.3/0.6; after the target is reached the existing trail is kept: 0.4 %
(gold 8 $) under the highest high, never under the target):
  target K × base gap, K ∈ {1, 2, 3, 4}   (base gap: 0.65 % crypto, 15 $ gold → 0.65 / 1.3 / 1.95 / 2.6 %)
  stop P % under entry, P ∈ {1.5, 2, 3, 5}
  time limit T open-market hours, T ∈ {48, 96}
  = 32 candidates; CURRENT = K1 P5 T48 (record 1.0) is reported for comparison. Entry spacing stays the base gap for all.
Data: the same 7 assets and period as exits-0.6, split in half by time (each half starts empty).
Selection (FIRST half only): drop candidates with net <= 0; among the rest pick the highest net; ties → lower drawdown.
Verification (SECOND half, not used for selection): the chosen rule must have net > 0 AND net > CURRENT's net there
AND a positive net on at least 4 of the 7 assets in the second half.
If verification fails, the verdict is «no rule passes» and record 1.0 stays. Nothing changes in the app or the record
without the owner's explicit approval; the report states the result plainly, win rate and drawdown included.
