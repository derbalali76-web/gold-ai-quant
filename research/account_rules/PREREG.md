# account-rules-0.1 — two rules for the virtual account (owner 2026-12-08)

Written before the run. Owner: «لا تجعل التطبيق يشتري وفقط بل يشتري اذا ظهرت فرصة حقيقية ويبيع اذا تحقق ان السعر
سينزل … ابدأ لكن ليس بقواعد صارمة ثم طبق النقطة 2».

Replay (same machinery as idea-replay-0.1: point-in-time trend and levels every 4 h from 2024-12-01, XAU BTC ETH SOL,
archives in market_data/) of the paper-portfolio-0.2 account: one trade at a time per asset, 1000 USD, cash ideas
BUY_NOW (next H1 open) and WAIT_DIP (low reaches buy_at while the idea is active, 24 h), all sold at the target or at
the stop = the idea's cancel level capped at −1.5 % (−25 USD gold); fees as ledger/portfolio.py.

Variants
- BASE: the account as it runs today.
- FLIP (rule 2): also sell at the next H1 open when, at a later 4 h sample while in the trade, the holder idea is
  SELL_REBUY («بِع الآن» for a holder).
- SOFT-p (rule 1, «ليس صارمة»): buy only when the outcome3 table (models/scenario_history.json, the app's own
  scenario numbers) gives P(target first) ≥ p for that entry, stop and target; p in {0.45, 0.50, 0.55}. A cell
  outside the table = allowed (no evidence = no block). Also SOFT-p + FLIP.

Reported per asset and all together, development (t < 2026-06-01) and holdout (≥ 2026-06-01): trades, win rate,
account return %, maximum drawdown %. A variant is BETTER when its return is higher than BASE in BOTH periods for the
assets together and not lower on more than one asset in the holdout. Limits: 4 h samples (live runs every hour); the
outcome3 table was estimated on the same history (in-sample for development); a past result is not a promise.
