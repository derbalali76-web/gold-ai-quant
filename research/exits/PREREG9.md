# entry-0.2 — pre-registered before running (owner 2026-12-21 «نعم» to «a pre-registered study of WHEN to show a buy zone»)
Why: exits-0.8 showed no target / stop / time limit turns the entries positive; the edge is lost in the second half.
The exit is fixed to the owner's rule, record 1.0: target +0.65 % (gold +15 $) then the existing trail, exit at −5 %
or after 48 open-market hours. Same plans, 7 assets and period as exits-0.3 … 0.8.
Candidates (filters on the entry; t = the plan's time, finished bars only):
  ALL    — every plan (today)
  D20    — last daily close above its 20-day average
  DUP    — the 50-day average is rising (today's above its value 10 days earlier)
  H4UP   — last 4-hour close above its 50-bar average
  D20+H4 — D20 and H4UP together
  DUP+DIP— DUP and only «buy at the support» plans
  D50    — already SEEN in entry-0.1 (positive in both halves there); reported, but it cannot be adopted on this run:
           if it ranks first, the verdict names the next passing candidate and D50 goes to a live forward test.
Selection (FIRST half only): drop candidates with net <= 0; pick the highest net; ties → lower drawdown.
Verification (SECOND half): net > 0 AND net > ALL AND >= 300 trades AND a positive net on >= 4 of 7 assets.
If it fails: «no filter passes», ALL stays. Nothing changes in the app or the record without the owner's approval.
This file is committed before the run and only the result is appended afterwards.

## Result (CI run 50762971560, 2026-12-21)
Ranked on the first half (net > 0): D20+H4 (+34.7), D20 (+1.3). Selected: D20+H4 (drawdown 119, win 84.2 %, 1758 trades).
Second half: D20+H4 net −29.7 (ALL −443.2), positive on 2 of 7 assets → verification FAILS.
Verdict: no filter passes; ALL stays. Full period: D20+H4 +0.4 (dd 218), ALL −373.5 (dd 661).
D50 (seen before, not adoptable here): first half −4.1, second half +74.1, full +64.6 (dd 253, win 83.6 %, 4265 trades);
with the exit of record 1.0 it is no longer positive in both halves, so it does not confirm entry-0.1's observation.
Reading: the trend filters cut the loss a lot (−374 → about 0 … −70) but none is positive in both halves.
