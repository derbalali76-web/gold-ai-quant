# news-tails-0.1 — catching the tails of US data releases (owner 2026-12-10 «نعم»)

Written before the run. Owner: «هل يمكن استغلال هذه الاخبار لتنفيذ صفقات واصطياد الذيول؟».
No reliable history of every release date is at hand, so the test uses the US data hour itself: every weekday, the
H1 bar that contains 08:30 New York time (13:00 UTC in winter, 12:00 UTC in summer) — the hour of NFP, CPI, PPI,
retail sales, jobless claims. Orders are placed before the hour opens, so nothing is chosen after the fact.
Baseline: the same orders at the same weekdays 3 hours later (no data release) — the news effect is the difference.
At the bar's open p0, with A = ATR(H1) before it: a BUY limit at p0 − k·A (k = 1, 2, 3), live for that bar and the next.
Filled → two exits measured: T (+0.65 %, gold +15 USD) or back to p0 (the whole tail). No stop; still open after 48 H1
bars → closed at that close (counted as OPEN with its loss). The SELL mirror (sell p0 + k·A, buy back −T / at p0) too.
Fees: crypto 0.075 % a side, gold 1 USD a side. XAU BTC ETH SOL, 2024-12 → 2026-12; dev / holdout / all.
Reported: fill %, win %, open-after-48h % and their mean loss, mean net % per filled trade, per asset and k, news hour vs
baseline. Decision (set now): worth building only if a variant's mean net per trade is > 0 in dev AND holdout, with
≥ 30 fills in the holdout, and better than its baseline.
