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

## Result (CI run 50616010792, 2026-12-20)
Selected on the first half: T48+P3 (net 167, drawdown 178, win rate 79.8%).
Second half: T48+P3 net -344 (BASE -3880). It beats BASE but its net is below 0, so verification FAILS. Verdict: no rule passes; BASE stays by the rule.
Full period (both halves): T48+P3 net -177 (drawdown 505), T0+P3 net -163 (drawdown 509), T24+P3 net -243 (drawdown 539), T48+P5 net -367 (drawdown 661), BASE net -7096 (drawdown 11571).
Reading: every rule in the grid loses money over the full period and in the second half. The rules only reduce the losses. Among them, T48+P3 is the least bad on drawdown and T0+P3 on net.
