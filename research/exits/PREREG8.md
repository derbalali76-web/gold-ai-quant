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

## Result (CI run 50754148833, 2026-12-21)
Selected on the first half: K1+P3+T48 (net +164.8, drawdown 177.7, win rate 79.8 %, positive on 5 of 7 assets).
Second half: K1+P3+T48 net −344.7 (CURRENT −439.6), positive on 1 of 7 assets only → verification FAILS.
Verdict: no rule passes; record 1.0 stays.
Full period: no candidate of the 32 has a positive net. Best: K1+P3+T48 −180.6 (dd 504.5, win 79.4 %);
CURRENT (K1+P5+T48) −369.9 (dd 660.6, win 83.4 %). Every larger target (K2, K3, K4) is worse than K1.
Reading: changing the target, stop or time limit only reduces the loss; it does not turn these entries positive.
The first half is positive for most rules and the second half negative for all — the entries themselves lose their edge
in the second half, so the next question is the entry, not the exit.
