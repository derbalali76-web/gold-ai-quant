# entry-0.1 — pre-registered before running (owner 2026-12-20 «افعل كل ما يلزم»)
Why: exits-0.6 showed every exit rule loses over the full period; exits only shrink the loss. So the question moves to
WHEN to buy. The exit is fixed to the adopted rule: 48 open-market hours + 3 % (our-trades-0.5.3).
Candidates (entry filters on the same plans as exits-0.3..0.6, same 7 assets and period):
  ALL       — every plan (today's rule)
  DIP       — only «اشترِ عند الدعم» (no «اشترِ الآن»)
  D50       — only when the last daily close (finished days only) is above its 50-day average
  DIP+D50   — both
  H200      — only when the last hourly close is above its 200-hour average
  DIP+H200  — both
Selection (FIRST half only), same order as PREREG6:
 1. Drop every candidate whose net <= 0.
 2. If any left has win rate >= 70 %: pick the lowest max drawdown among those. Otherwise the highest net.
 3. Ties: higher net.
Verification (SECOND half): the pick must have net > 0 AND net > ALL. Otherwise: "no filter passes", ALL stays.
Also required for adoption: at least 300 trades in the second half (a filter that barely trades proves nothing).
The owner decides; this file is committed before the run and is not edited afterwards except to append the result.

## Result (CI run 50626446390, 2026-12-20)
Selected on the first half by the pre-registered order: DIP (drawdown 80, win 78.2 %, net +54).
Second half: DIP net -124 → verification FAILS. Verdict: no filter passes; ALL stays.
Observation, NOT a pass (seen after the results, so it cannot be adopted on this run): D50 (buy only when the last daily
close is above its 50-day average) is the only filter with a positive net in BOTH halves (+18, +38; full +54, drawdown
200 vs 504 for ALL, win 80.4 %). It needs its own forward test, recorded from now on, before anyone relies on it.
