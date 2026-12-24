"""Public Telegram channel @ai_quant_record (owner 2026-12-24): the official record «صفقاتنا» (record-1.3) as it
happens — every trade when it is recorded, then its result, wins AND losses, nothing chosen afterwards — a pinned
message that explains the record, and a weekly summary every Friday after the gold close.

Runs after the record is committed (record.yml → record.sh). Needs two repository secrets: TELEGRAM_BOT_TOKEN (from
@BotFather) and TELEGRAM_CHAT_ID (@ai_quant_record; the bot is an admin that may post and edit). Without them it
does nothing. Only trades opened from LIVE_SINCE (the start of the live record) are posted. State:
studies/telegram_state.json (what was posted), committed with the next record run. The first run pins the
explanation and starts from there: the trades already recorded that day are counted in one line, not flooded.
"""
from __future__ import annotations

import json
import os
import sys
import urllib.parse
import urllib.request
from datetime import datetime, timedelta, timezone
from pathlib import Path

FILES = {"b": "studies/our_trades_05.jsonl", "s": "studies/our_sells_06.jsonl"}
STATE = "studies/telegram_state.json"
LIVE_SINCE = "2026-12-24"
LINK = "https://github.com/derbalali76-web/ai-quant-ledger"
NAMES = {"XAU": "الذهب XAU/USD", "BTC": "بيتكوين BTC", "ETH": "إيثريوم ETH", "SOL": "سولانا SOL", "XRP": "XRP",
         "BNB": "BNB", "DOGE": "دوجكوين DOGE"}
MAX_PER_RUN = 12

PINNED = (
    "📌 ما هذه القناة؟\n\n"
    "هنا تُنشر كل صفقة يسجّلها «السجل العلني» لتحليل AI QUANT لحظة تسجيلها، ثم نتيجتها: الرابحة والخاسرة، "
    "دون حذف أو اختيار.\n\n"
    "القواعد ثابتة ومنشورة:\n"
    "• الهدف: 15$ في الذهب، و0.65% في العملات الرقمية\n"
    "• الخروج عند خسارة 5%، أو بسعر السوق بعد 48 ساعة تداول\n"
    "• النتائج تُعرض قبل الرسوم وبعدها\n\n"
    "كل سطر محفوظ في سجل لا يمكن تعديله (سلسلة hash) ويتحقق منه أي أحد:\n"
    f"{LINK}\n\n"
    "تحليل للمعلومة والبحث فقط، وليس نصيحة مالية. القرار قرارك."
)


def px(v) -> str:
    v = float(v)
    return f"{v:,.2f}" if v >= 10 else (f"{v:,.4f}" if v >= 1 else f"{v:,.6f}")


def pct(v) -> str:
    return ("+" if v >= 0 else "−") + f"{abs(v):.2f}%"


def fee_pct(asset: str, entry: float) -> float:
    return 2 / entry * 100 if asset == "XAU" else 0.15          # gold: 2 $ buy + sell; crypto: 0.15 % both sides


def target(side: str, asset: str, entry: float) -> float:
    if asset == "XAU":
        return entry + 15 if side == "b" else entry - 15
    return entry * (1.0065 if side == "b" else 0.9935)


def open_text(side: str, d: dict) -> str:
    a, e = NAMES.get(d["asset"], d["asset"]), float(d["entry"])
    stop = e * (0.95 if side == "b" else 1.05)
    head = f"🟢 {a} — شراء مسجّل" if side == "b" else f"🔴 {a} — بيع مسجّل (لمن يملك الأصل: بيع ثم إعادة شراء أدنى)"
    return "\n".join([head, f"الدخول {px(e)} · الهدف {px(target(side, d['asset'], e))}",
                      f"الخروج عند {px(stop)} (5%) أو بعد 48 ساعة تداول",
                      f"رقم {d['id']} — النتيجة تُنشر هنا ربحاً كانت أو خسارة. ليس نصيحة مالية."])


def close_text(side: str, kind: str, d: dict) -> str:
    a, p = NAMES.get(d["asset"], d["asset"]), float(d["pnl_pct"])
    net = p - fee_pct(d["asset"], float(d["entry"]))
    if kind == "WIN":
        head = "✅ ربح"
    elif d.get("why") == "time":
        head = "⌛ انتهت 48 ساعة"
    else:
        head = "❌ خسارة"
    word = "شراء" if side == "b" else "بيع"
    return f"{head} — {a} ({word} رقم {d['id']}): {pct(p)} قبل الرسوم، {pct(net)} بعدها"


def load(root: Path) -> list:
    """(key, side, kind, data, recorded_at) for live trades, in the order they were recorded."""
    out = []
    for side, f in FILES.items():
        p = root / f
        if not p.exists():
            continue
        for x in p.read_text(encoding="utf-8").splitlines():
            if not x.strip():
                continue
            e = json.loads(x)
            d = e.get("data") or {}
            if str(d.get("opened", "")) < LIVE_SINCE or e.get("kind") not in ("OPEN", "WIN", "STOP"):
                continue
            out.append((f"{side}:{d['id']}:{'OPEN' if e['kind'] == 'OPEN' else 'CLOSE'}", side, e["kind"], d,
                        e.get("recorded_at", "")))
    out.sort(key=lambda t: (t[4], 0 if t[2] == "OPEN" else 1))
    return out


def weekly(events: list, now: datetime) -> str | None:
    """Friday after 21:00 UTC: the trades CLOSED this week (Monday 00:00 UTC on)."""
    start = (now - timedelta(days=now.weekday())).replace(hour=0, minute=0, second=0, microsecond=0)
    closed = [(s, k, d) for _, s, k, d, _ in events if k != "OPEN" and str(d.get("closed", "")) >= start.isoformat()[:19]]
    if not closed:
        return None
    wins = sum(1 for _, k, _ in closed if k == "WIN")
    nets = [float(d["pnl_pct"]) - fee_pct(d["asset"], float(d["entry"])) for _, _, d in closed]
    return (f"📊 ملخص الأسبوع (من {start:%Y-%m-%d})\n"
            f"صفقات أُغلقت: {len(closed)} — رابحة {wins}، غير رابحة {len(closed) - wins}\n"
            f"مجموع النتائج بعد الرسوم: {pct(sum(nets))} (كل صفقة بنفس الحجم)\n"
            "كل الصفقات منشورة أعلاه، والسجل كاملاً في الرابط. ليس نصيحة مالية.")


def api(token: str, method: str, params: dict) -> dict | None:
    body = urllib.parse.urlencode(params).encode()
    try:
        with urllib.request.urlopen(f"https://api.telegram.org/bot{token}/{method}", body, timeout=20) as r:
            j = json.loads(r.read().decode())
            return j if j.get("ok") else None
    except Exception as exc:  # noqa: BLE001
        print("telegram:", method, type(exc).__name__)
        return None


def send(token: str, chat: str, text: str, link: bool = True) -> int | None:
    j = api(token, "sendMessage", {"chat_id": chat, "text": text + (f"\n{LINK}" if link else ""),
                                   "disable_web_page_preview": "true"})
    return (j or {}).get("result", {}).get("message_id") if j else None


def main(argv, now: datetime | None = None) -> int:
    root = Path(argv[1]) if len(argv) > 1 else Path(".")
    token, chat = os.environ.get("TELEGRAM_BOT_TOKEN", ""), os.environ.get("TELEGRAM_CHAT_ID", "")
    if not token or not chat:
        print("telegram: no secrets, nothing posted")
        return 0
    now = now or datetime.now(timezone.utc)
    events = load(root)
    st_path = root / STATE
    st = json.loads(st_path.read_text()) if st_path.exists() else {}
    if st.get("v") != 2:                        # the old poster's state, or none: start the channel
        st = {"v": 2, "posted": [], "pinned": None, "week": None}
    posted = set(st["posted"])
    if not st["pinned"]:
        mid = send(token, chat, PINNED, link=False)
        if mid is None:
            return 0
        api(token, "pinChatMessage", {"chat_id": chat, "message_id": mid, "disable_notification": "true"})
        st["pinned"] = mid
        if events:
            n_open = sum(1 for e in events if e[2] == "OPEN")
            send(token, chat, f"بدأ السجل الحي في {LIVE_SINCE}: {n_open} صفقة سُجّلت حتى الآن، "
                              "وكلها في الرابط. من الآن تُنشر كل صفقة هنا لحظة تسجيلها.")
            posted |= {e[0] for e in events}
    sent = 0
    for key, side, kind, d, _ in events:
        if key in posted:
            continue
        if sent >= MAX_PER_RUN:
            break
        text = open_text(side, d) if kind == "OPEN" else close_text(side, kind, d)
        if send(token, chat, text) is None:
            break
        posted.add(key)
        sent += 1
    wk = now.strftime("%G-W%V")
    if now.weekday() == 4 and now.hour >= 21 and st.get("week") != wk:
        t = weekly(events, now)
        if t is None or send(token, chat, t) is not None:
            st["week"] = wk
    st["posted"] = sorted(posted)
    st_path.write_text(json.dumps(st, ensure_ascii=False) + "\n")
    print("telegram: sent", sent)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
