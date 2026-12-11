# hysteresis-0.1 — fewer flips without losing accuracy? (owner 2026-12-11)

Written before the run. The live record flips the HOURS direction ≈ 10 times a day per asset (2026-12-10/11).
Samples: every HOUR (the ledger's cadence) 2026-01-01 → end for HOURS; every day 2024-12 → end for WEEK / MONTH;
XAU BTC ETH SOL XRP BNB DOGE (owner 2026-12-11: every asset of the app; XRP / BNB / DOGE bars fetched from Binance's public mirror in CI), point-in-time; S / R = nearest support / resistance of any strength beyond the gap, both required
(as VIEW-1.1 after 2026-12-11). Outcome of a shown forecast at t: which of S.top / R.bottom (at t) is touched first
(HOURS 48 H1 bars, WEEK 7 d, MONTH 30 d); neither = dropped from accuracy, kept for flips.
  NEAR = today: the nearer of S / R in ATR (tie < 0.25 ATR → daily market).
  HYST(h) = keep the previous forecast; switch only when the other level is nearer by ≥ h ATR (or when the previous
            forecast had no levels / one side). Candidate h = 0.5; 0.25 and 1.0 reported only.
Decision (set now), per frame: HYST(0.5) is adopted if it at least HALVES the direction flips per asset per day AND its
accuracy is no more than 1 point below NEAR's, in the development part and in the holdout (HOURS: 2026-01 → 05 / 06 →;
WEEK / MONTH: before / after 2026-06-01).
