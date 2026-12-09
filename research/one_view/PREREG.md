# one-view-0.1 — one forecast per asset, applied to cash and holder (owner 2026-12-09)

Written before the run. Owner: «يجب ان يكون تناغم بين املك اصل واملك سيولة» — the app must not say «buy» to cash and
«sell» to holders from two opposite forecasts. One forecast per asset, two roles.

Every 4 h from 2024-12-01, XAU BTC ETH SOL, point-in-time levels (account_rules.at). S = nearest STRONG support below
the price (tests ≥ 3, ≥ 2 timeframes), R = nearest STRONG resistance above. Distances in ATR(H1):
dS = (price − S.top)/ATR, dR = (R.bottom − price)/ATR. FORECAST = DOWN-first if dS < dR, UP-first otherwise
(only one level → that one; |dS − dR| < 0.25 → the daily market decides: D50 DOWN → DOWN-first). Entry bar = the next H1.
Accuracy: within 48 H1 bars, DOWN-first right if S.top is touched before R.bottom (UP-first the reverse); neither → none.

Roles (target T = 0.65 %, gold 15 USD), outcome within 48 H1 bars after the fill, else closed at the last close:
- DOWN cash   : limit buy at S.top (armed 24 bars), sell at +T, cancel at S.bottom − 0.5 ATR   (= today's buy signal)
- DOWN holder : sell at the entry open, buy back at S.top (armed 24 bars); buy back anyway at the cancel = entry +
                (entry − S.top) or at the close of bar 24
- UP cash     : buy at the entry open, sell at R.bottom, cancel = entry − (R.bottom − entry)
- UP holder   : keep; sell at R.bottom (armed 24 bars), buy back at −T, cancel R.top + 0.5 ATR   (= today's sell signal)
Variant BAL (loss no bigger than profit): DOWN cash cancel = S.top − T; UP holder cancel = R.bottom + T.
Fees: crypto 0.075 % per side, gold 1 USD/oz per side. Holder results are measured against simply keeping the asset.
Reported per forecast × role, dev (< 2026-06-01) and holdout: n, win %, mean net % per trade, per week; accuracy.
Decision rule (set now): a role is shown only if its holdout mean net % > 0 with n ≥ 30.
