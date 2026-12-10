# news-tails-0.2 — the same tails with a stop and a bigger target (owner 2026-12-10)

Written before the run. Owner: «ماذا لو اضفت لها وقف خسارة ... وزدت في نسبة الربح». news-tails-0.1 again (same hours,
same orders at p0 ∓ k·A, k = 2, 3, live 2 bars, BUY and SELL, news hour vs baseline 3 h later, same fees), with
  target = entry ± m·A, m = 1, 2, 3   (A = ATR(H1) before the hour)
  stop   = none, or entry ∓ s·A, s = 1, 2  (if a bar touches both, the stop counts first)
  48 H1 bars, then closed at the close.
18 variants per side — many tries: a variant counts only if mean net > 0 in dev AND holdout, ≥ 30 holdout fills, and
above its baseline; with this many tries one passing by luck is possible, so a pass is shown as such.
