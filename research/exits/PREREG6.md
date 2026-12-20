# exits-0.6 — pre-registered before running (owner 2026-12-20, approved selection order)
Question: which exit rule should the account use, judged on three criteria (net, max drawdown, win rate)?
Candidates: time limit T ∈ {0, 24, 48, 72} hours × stop % P ∈ {0, 3, 5, 7}, same entry rules as exits-0.3 (BASE = no exit).
Data: the same 7 assets and period as exits-0.3/0.5. The period is split in half by time.
Selection (on the FIRST half only):
 1. Drop every candidate whose net is <= 0.
 2. Among the rest, if the win rate is >= 70%, pick the one with the lowest max drawdown.
    Otherwise pick the one with the highest net.
 3. Ties: higher net wins.
Verification (on the SECOND half, not used for selection): the chosen rule must have net > 0 and net > BASE on the second half.
If verification fails, the verdict is "no rule passes" and BASE stays. The owner decides the final rule; the report states the result plainly.
Note: each half starts with empty state (no open trades carried over), so the halves are approximate.
