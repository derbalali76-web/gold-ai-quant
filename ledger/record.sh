#!/usr/bin/env bash
# One hourly recording pass: ledger update -> verify -> monitor -> daily anchor -> commit -> push.
# If another run (or a manual change) pushed first, start again from the fresh head with the SAME inputs instead of
# losing the hour: an issue can only be recorded within 75 minutes, so a rejected push must never drop it.
# usage: record.sh INPUT_DIR REPO_DIR   (issue_*.json from issue.py, snap_*.json from the server, issuer.txt)
# Run a COPY of this script (the workflow copies it out of the repository): a reset to the fresh head may change it.
set -u
IN="$1"
cd "${2:-$(dirname "$0")}"
git config user.name ai-quant-ledger
git config user.email ledger@users.noreply.github.com
ots_ready=0
for attempt in 1 2 3 4; do
  if [ "$attempt" -gt 1 ]; then
    echo "push rejected: retrying from the fresh head (attempt $attempt)"
    sleep $((attempt * 5))
    git fetch -q origin main && git reset -q --hard origin/main || continue
  fi
  python3 ledger.py update "$IN"/issue_*.json "$IN"/snap_XAU.json "$IN"/snap_BTC.json "$IN"/snap_ETH.json \
    "$IN"/snap_SOL.json "$IN"/snap_XRP.json "$IN"/snap_BNB.json "$IN"/snap_DOGE.json || exit 1
  python3 ledger.py verify || exit 1
  # trade engine live paper record (own files trade_engine/*; a failure here never blocks the range ledger)
  [ -f "$IN/te_input.json" ] && { python3 te_live.py update "$IN/te_input.json" . || echo "trade engine: update failed"; }
  # are the files running here the canonical ones (gold-ai-quant ledger/MANIFEST.json)? reported, never blocking
  [ -f verify_copy.py ] && { python3 verify_copy.py || true; }
  # Render server life (restarts, outages, memory) kept here, because the server's own disk is wiped on restart
  [ -f "$IN/health.json" ] && { python3 server_watch.py apply "$IN/health.json" . || true; }
  # one decision state per asset for the app (decision-state-1), after the day's ADVICE and the trade engine
  [ -f decision_state.py ] && { python3 decision_state.py apply "$IN" . || true; }
  # study advice-units-0.1 (pre-registered): pre-emptive sell vs hold vs sell-after-break, in units after fees
  [ -f advice_units.py ] && { python3 advice_units.py . || true; }
  # the daily market state (2026-12-08, the app's method: buy only while the daily market is up)
  [ -f market.py ] && { python3 market.py fetch . || true; }
  # 2026-12-15 (owner: the calendar a day old): the ForexFactory week, kept here hourly for the app when its own fetch fails
  if curl -sf -m 20 -A "Mozilla/5.0 (AIQuant ledger)" https://nfs.faireconomy.media/ff_calendar_thisweek.json -o /tmp/ff.json \
     && python3 -c "import json,sys; a=json.load(open('/tmp/ff.json')); sys.exit(0 if isinstance(a,list) and a else 1)"; then
    cp /tmp/ff.json studies/calendar_ff.json
  else echo "calendar: ForexFactory fetch failed (kept the previous copy)"; fi
  # beginner-ideas-0.1 (pre-registered): every «ماذا أفعل؟» idea and what happened after it
  [ -f ideas.py ] && { python3 ideas.py "$IN" . || true; }
  # lean-targets-0.1 (pre-registered 2026-11-26): does «صعود / هبوط نحو X» come true, and how fast?
  [ -f weekly_check.py ] && { python3 weekly_check.py . || true; }
  [ -f lean.py ] && { python3 lean.py "$IN" . || true; }
  # forecast-0.1 (pre-registered 2026-11-28): multi-horizon direction forecasts that learn from their own results
  [ -f forecast.py ] && { python3 forecast.py . || true; }
  # paper-portfolio (0.3 since 2026-12-08: the trend method): virtual 1000 USD per asset trading the hours ideas
  [ -f portfolio.py ] && { python3 portfolio.py . || true; }
  # «صفقاتنا» (2026-12-04): every buy-then-sell / sell-then-buy idea as a trade with its duration (display only)
  [ -f trades.py ] && { python3 trades.py . || true; }
  # «صفقاتنا» our-trades-0.1 (2026-12-09): a trade every time the app said «اشترِ عند X»; wins and open trades
  [ -f ourtrades.py ] && { python3 ourtrades.py . || true; }
  # «صفقاتنا — بيع ثم إعادة شراء» (our-sells-0.1, 2026-12-11)
  [ -f oursells.py ] && { python3 oursells.py . || true; }
  # 2026-12-24: the Telegram channel posts the official record right after it is written (same hour)
  # 2026-12-24 (owner: a professional channel): result chart cards need Pillow with Arabic shaping (raqm) — best effort
  if [ -f telegram_post.py ] && [ "${DRY_RUN:-false}" != "true" ] && [ "${tg_ready:-0}" = 0 ]; then
    pip install -q pillow arabic-reshaper python-bidi >/dev/null 2>&1 || true
    python3 -c "from PIL import features; import sys; sys.exit(0 if features.check('raqm') else 1)" 2>/dev/null \
      || { sudo apt-get install -y -qq libraqm0 >/dev/null 2>&1 || true; }
    command -v ffmpeg >/dev/null 2>&1 || { sudo apt-get install -y -qq ffmpeg >/dev/null 2>&1 || true; }   # TikTok drafts
    tg_ready=1
  fi
  # 2026-12-24 (owner: the same trade posted twice): a rejected push resets the checkout, and with it what was already
  # posted — the state of the last attempt is kept outside the checkout and restored first, so a retry never reposts
  if [ -f telegram_post.py ] && [ "${DRY_RUN:-false}" != "true" ]; then
    # 2026-12-27 (again twice): and main may have moved while this run was starting — read its state as it is NOW.
    # Without that answer nothing is posted this time; the next hour posts it (late is better than twice).
    if git fetch -q origin main && git show origin/main:studies/telegram_state.json > "$IN/tg_main.json"; then
      TG_STATES="$IN/tg_main.json:$IN/tg_state.json" python3 telegram_post.py . || true
    else echo "telegram: main's state not read, nothing posted this time"; fi
    [ -f studies/telegram_state.json ] && cp studies/telegram_state.json "$IN/tg_state.json"
  fi
  # studies-chain-0.1 (2026-12-20): the trade records join the hash chain (studies/chain.jsonl)
  [ -f studies_chain.py ] && { python3 studies_chain.py update . || true; }
  # the public results page (results-page-0.1, 2026-12-10): per-frame forecast results, latest and running ones
  [ -f results.py ] && { python3 results.py . || true; }
  python3 monitor.py --issuer "$IN/issuer.txt" "$IN"/snap_XAU.json "$IN"/snap_BTC.json "$IN"/snap_ETH.json \
    "$IN"/snap_SOL.json | tee monitor.txt
  # daily external anchor (OpenTimestamps -> Bitcoin; best effort, never blocks the record)
  d=$(date -u +%F); mkdir -p anchors
  if [ ! -f "anchors/$d.txt" ]; then
    printf '%s  ledger.jsonl head at %s (lines: %s)\n' \
      "$(tail -n1 ledger.jsonl | python3 -c 'import json,sys;print(json.loads(sys.stdin.read())["hash"])')" \
      "$(date -u +%FT%TZ)" "$(wc -l < ledger.jsonl)" > "anchors/$d.txt"
    if [ -s studies/chain.jsonl ]; then
      printf '%s  studies/chain.jsonl head (lines: %s)\n' \
        "$(tail -n1 studies/chain.jsonl | python3 -c 'import json,sys;print(json.loads(sys.stdin.read())["hash"])')" \
        "$(wc -l < studies/chain.jsonl)" >> "anchors/$d.txt"
    fi
  fi
  if [ "$ots_ready" = 0 ]; then pip install -q opentimestamps-client >/dev/null 2>&1 && ots_ready=1; fi
  if [ "$ots_ready" = 1 ]; then
    [ -f "anchors/$d.txt.ots" ] || timeout 120 ots stamp "anchors/$d.txt" || rm -f "anchors/$d.txt.ots"
    for f in anchors/*.ots; do [ -f "$f" ] && timeout 60 ots upgrade "$f" >/dev/null 2>&1 || true; done
  fi
  if [ "${DRY_RUN:-false}" = "true" ]; then echo "dry run: nothing committed"; git status --short; exit 0; fi
  git add -A
  git diff --cached --quiet && { echo "nothing new"; exit 0; }
  git commit -q -m "ledger: $(date -u +%Y-%m-%dT%H:%MZ) head $(tail -c 80 ledger.jsonl | grep -o '"hash":"[0-9a-f]\{12\}' | cut -d'"' -f4)"
  if git push -q origin HEAD:main; then echo "recorded on attempt $attempt"; exit 0; fi
done
echo "could not push after 4 attempts"
exit 1
