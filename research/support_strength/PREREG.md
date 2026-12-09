# support-strength-0.1 — every support, its strength and its bounce rate; trades without a stop (owner 2026-12-09)

Written before the run. Owner: «لا اشترط ان يكون الدعم قويا ... احسب قوة الدعم ونسبة ارتداد السعر منه والمستخدم هو من
يقرر»; «صفقاتنا»: buy at the level, +0.65 % then wait while it still rises, else stays OPEN (no stop).

Every 4 h from 2024-12-01, XAU BTC ETH SOL, point-in-time levels (account_rules.at). S = the nearest support zone below
the price at least the minimum gap away (15 USD gold / 0.65 % crypto), ANY strength. Strength:
  STRONG = tests ≥ 3 and ≥ 2 timeframes; MEDIUM = (tests ≥ 3, 1 timeframe) or (tests = 2, ≥ 2 timeframes); WEAK = rest.
reach  = S.top touched within 24 H1 bars.
bounce = once touched, +T (0.65 %, gold 15 USD) from S.top before S.bottom − 0.5 ATR(H1), within 48 bars (neither = drop).
Trade (no stop, the «صفقاتنا» rule): bought at S.top on the touch; after +T is reached it trails (sold when the price
falls 0.4 % / gold 8 USD under the peak); WIN = sold, with its profit %. Not reached in 30 days = OPEN at that point:
its loss % then and its worst loss. Reported per strength (and per asset): n, reach %, bounce %, win % in 1 / 7 / 30 days,
median profit of the wins, median days to win, open % after 30 days and their median loss; development and holdout.

Correction before the second run (the first one counted the touch bar's high, which comes before its low when the
price falls to the level): ups are counted from the bar after the touch only. The first run is discarded.
