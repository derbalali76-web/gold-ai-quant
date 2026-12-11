# behavior-0.1 — do the professional trader's patterns predict what comes next? (owner 2026-12-11)

Written before the run. Owner: makers push the price above a resistance, sell to the FOMO buyers, then it falls;
«اريده ان يفكر كإنسان متداول محترف».

Bars: H1, XAU (Dukascopy) and BTC ETH SOL XRP BNB DOGE (Binance, volume and taker-buy volume), 2023-01 → end.
Outcome of an event at the close of bar t: within the next 24 H1 bars, does the price first move 1 ATR(14, H1) AGAINST
the event's push (reversal) or 1 ATR WITH it (continuation)? Both in one bar / neither = dropped.
Baseline: the same race from every bar (≈ 50 %).
  P1 TRAP: the bar's high breaks the highest high of the previous 48 bars, the bar CLOSES back under that high, and the
     upper wick is ≥ 50 % of its range (mirror for lows). Predicted: reversal.
  P2 FOMO: the bar's range ≥ 3 × ATR and, for crypto, its volume ≥ 3 × the median of the previous 20 bars.
     Reported both ways (reversal or continuation) — no side predicted in advance.
  P3 DISTRIBUTION (crypto): the price rose ≥ 1 ATR over the last 12 bars while the taker-buy share of volume over them
     was < 47 % (mirror: fell while taker-buy share > 53 %). Predicted: reversal.
  P4 NFP: the first H1 bar after the US jobs report (first Friday, 12:30 / 13:30 UTC). Reported both ways.
Not tested (no history here): funding rates, general news headlines.
Decision (set now), per pattern: it enters the app (warning in the card, notification, grade input) only if its predicted
side happens ≥ 58 % of the time, ≥ 5 points above the baseline, with ≥ 100 events, in DEV (2023-01 → 2025-05) AND in
HOLDOUT (2025-06 → end). For P2 / P4 the side is the one that reached the rule in DEV; HOLDOUT must confirm it.
Grades (A / B / C for the forecast itself) are a second part, run after this one.
