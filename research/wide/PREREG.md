# wide-0.1 — a wide, pre-registered search for a rule that makes money (owner 2026-12-21 «جرب كل ما هو متاح، فكر خارج الصندوق»)
Why: the app's own entries (support/resistance plans) lose net after fees (exits-0.8, entry-0.2). This study leaves them
and tests whole families of simple, well-known long-only rules on the H1 bars of all 7 assets, with the ledger's fees
(round trip: gold 0.05 %, BTC/ETH/BNB 0.16 %, SOL/XRP/DOGE 0.22 %), from the first bar each asset has.
Families × parameters (25 rules), each buys at the next bar's open after the signal (no look-ahead):
  TREND N   — daily close above its N-day average: hold; exit at the first daily close below. N ∈ {20, 50, 100, 200}
  CROSS f/s — 1 day average f above s: hold. (f, s) ∈ {(10, 50), (20, 100), (50, 200)}
  DONCH N/M — daily close above the N-day high: buy; sell at the first close below the M-day low.
              (N, M) ∈ {(20, 10), (55, 20), (100, 50)}
  RSI2 L    — daily close above its 100-day average AND 2-day RSI below L: buy; sell when RSI2 > 70 or after 5 days.
              L ∈ {5, 10, 20}
  DROP z    — the 24 h return below −z × its 30-day std (hourly), with the daily close above its 100-day average:
              buy; sell after H hours. z ∈ {2, 3}, H ∈ {24, 72}
  BREAKH    — hourly close above the previous day's high, daily close above its 50-day average: buy; sell at that
              day's last hour. (1 rule)
  VOLLOW N  — TREND 50, but only while the 20-day volatility is below its 1-year median. (N = 50, 1 rule)
  4H-…      — the same families on 4-hour bars: TREND N ∈ {50, 100, 200}, DONCH (20,10) and (55,20), RSI2 L = 10.
Groups judged separately: GOLD (XAU), MAJORS (BTC, ETH), ALTS (SOL, XRP, DOGE, BNB).
Each asset's data is split in half by time. Selection per group on the FIRST half only: highest summed net among rules
with ≥ 20 trades per asset; ties → lower drawdown. Verification on the SECOND half: net > 0, positive on more than half
of the group's assets, ≥ 20 trades per asset, and net above buy-and-hold's net OR a drawdown at most half of buy-and-hold's.
Because 25 rules are searched, a rule that passes is still only a CANDIDATE: it goes to a live forward test, recorded from
the day it passes, before anything in the app changes. The owner decides. Only the result is appended to this file.
