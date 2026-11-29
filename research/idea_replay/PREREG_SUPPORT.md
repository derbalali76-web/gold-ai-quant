# support-0.1 — does a "strong" support bounce more often than a weak one?  (pre-registered 2026-11-29, before running)

Owner question: if a support is strong, shouldn't price bounce from it before breaking it?

SAMPLES: every 4 h from 2024-12-01 to 2026-11-20, per asset (XAU, BTC, ETH, SOL), levels from backend/goldquant/levels.compute_levels as of that
hour (only closed bars). Take the nearest support S1 below price. TOUCH: within the next 24 H1 bars the low first reaches S1.zone_high.
One event per (asset, touch bar): later samples that point at the same touch bar are dropped.
ENTRY = S1.zone_high (a limit buy as price enters the zone).
OUTCOME, bars from the touch bar on: BREAK if a low <= S1.zone_low - 0.5 x ATR_H1 comes first (touch bar included; same bar counts as BREAK);
BOUNCE if a high from the bar AFTER the touch reaches ENTRY x 1.0065 (XAU: +15) within 12 bars before any BREAK; else NEITHER.
STRENGTH (fixed now): STRONG = S1.tests >= 3 and len(S1.timeframes) >= 2; WEAK = the rest. Also reported (not decision): by tests, role_flip.
Dev = touches before 2026-06-01; holdout = after.
VERDICT on the holdout: USEFUL if bounce_rate(STRONG) - bounce_rate(WEAK) >= 0.08 in BOTH dev and holdout and STRONG holdout n >= 80;
NO_DIFFERENCE if |diff| < 0.04 in the holdout; otherwise UNCLEAR. Rates are bounce / (bounce + break + neither). Wilson 95 % intervals shown.
"Usually bounces" (what the owner asked for) = STRONG holdout bounce rate >= 0.70.
