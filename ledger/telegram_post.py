"""Public Telegram channel (owner 2026-12-07): every buy idea of the public record when it is recorded, then its
result — wins AND losses, the same lines as studies/beginner_ideas.jsonl, nothing chosen afterwards.

Runs after the record is committed (record.yml). Needs two repository secrets: TELEGRAM_BOT_TOKEN (from @BotFather)
and TELEGRAM_CHAT_ID (the channel, e.g. @ai_quant_record, with the bot as an administrator). Without them it does
nothing. State: studies/telegram_state.json (last posted seq), committed with the next record run.
Posted: HOURS cash ideas BUY_NOW / WAIT_DIP and their IDEA_RESULT. The first run only remembers where the record is.
"""
from __future__ import annotations

import json
import os
import sys
import urllib.parse
import urllib.request
from pathlib import Path

FILE = "studies/beginner_ideas.jsonl"
STATE = "studies/telegram_state.json"
LINK = "https://github.com/derbalali76-web/ai-quant-ledger"
NAMES = {"XAU": "الذهب XAU/USD", "BTC": "بيتكوين BTC", "ETH": "إيثريوم ETH", "SOL": "سولانا SOL", "XRP": "XRP",
         "BNB": "BNB", "DOGE": "دوجكوين DOGE"}
MAX_PER_RUN = 12


def px(v) -> str:
    v = float(v)
    return f"{v:,.2f}" if v >= 10 else (f"{v:,.4f}" if v >= 1 else f"{v:,.6f}")


def pct(v) -> str:
    return ("+" if v >= 0 else "−") + f"{abs(v):.2f}%"


def idea_text(seq: int, d: dict) -> str:
    a = NAMES.get(d["asset"], d["asset"])
    lines = [f"🟢 {a} — منطقة شراء (أفق ساعات)"]
    if d["kind"] == "BUY_NOW":
        lines.append(f"السعر في منطقة شراء عند {px(d['price'])}")
    else:
        lines.append(f"منطقة شراء عند الدعم {px(d['buy_at'])} (السعر الآن {px(d['price'])})")
    if d.get("sell_at"):
        lines.append(f"الهدف {px(d['sell_at'])}")
    if d.get("invalid"):
        lines.append(f"تُلغى تحت {px(d['invalid'])}")
    ch = []
    if d["kind"] == "WAIT_DIP" and isinstance(d.get("p_reach"), (int, float)):
        ch.append(f"وصول السعر للدعم {round(d['p_reach'] * 100)}%")
    if isinstance(d.get("p_bounce"), (int, float)):
        ch.append(f"الوصول للهدف قبل الإلغاء {round(d['p_bounce'] * 100)}%")
    if ch:
        lines.append(" · ".join(ch))
    lines.append(f"سجل عام رقم {seq} — النتيجة تُنشر هنا ربحاً كانت أو خسارة")
    lines.append("تحليل للمعلومة فقط، وليس نصيحة مالية.")
    return "\n".join(lines)


def result_text(ref: int, d: dict, r: dict) -> str | None:
    x = r.get("result") or {}
    e = x.get("exit")
    a = NAMES.get(d["asset"], d["asset"])
    if e == "NOT_FILLED":
        return f"⏸ {a}: لم يصل السعر إلى {px(d['buy_at'])} فلم تُنفّذ الفكرة (رقم {ref})"
    if e not in ("TARGET", "STOP", "END") or not isinstance(x.get("idea_pct"), (int, float)):
        return None
    fee = 0.15 if d["asset"] != "XAU" else 2 / float(d.get("buy_at") or d["price"]) * 100
    net = x["idea_pct"] - fee
    head = {"TARGET": "✅ الهدف تحقق", "STOP": "❌ أُلغيت بخسارة", "END": "⌛ انتهى الوقت"}[e]
    return f"{head} — {a}: {pct(x['idea_pct'])} قبل الرسوم، {pct(net)} بعدها (رقم {ref})"


def send(token: str, chat: str, text: str) -> bool:
    body = urllib.parse.urlencode({"chat_id": chat, "text": text + f"\n{LINK}", "disable_web_page_preview": "true"}).encode()
    try:
        with urllib.request.urlopen(f"https://api.telegram.org/bot{token}/sendMessage", body, timeout=20) as r:
            return json.loads(r.read().decode()).get("ok", False)
    except Exception as exc:  # noqa: BLE001
        print("telegram:", type(exc).__name__)
        return False


def posts(lines: list, after: int) -> list:
    idea = {e["seq"]: e["data"] for e in lines if e.get("kind") == "IDEA"}
    out = []
    for e in lines:
        if e["seq"] <= after:
            continue
        d = e["data"]
        if e["kind"] == "IDEA" and d.get("horizon") == "HOURS" and d.get("mode") == "cash" and d.get("kind") in ("BUY_NOW", "WAIT_DIP"):
            out.append((e["seq"], idea_text(e["seq"], d)))
        elif e["kind"] == "IDEA_RESULT":
            i = idea.get(d.get("ref"))
            if i and i.get("horizon") == "HOURS" and i.get("mode") == "cash" and i.get("kind") in ("BUY_NOW", "WAIT_DIP"):
                t = result_text(d["ref"], i, d)
                if t:
                    out.append((e["seq"], t))
    return out


def main(argv) -> int:
    root = Path(argv[1]) if len(argv) > 1 else Path(".")
    token, chat = os.environ.get("TELEGRAM_BOT_TOKEN", ""), os.environ.get("TELEGRAM_CHAT_ID", "")
    if not token or not chat:
        print("telegram: no secrets, nothing posted")
        return 0
    lines = [json.loads(x) for x in (root / FILE).read_text().splitlines() if x.strip()]
    st = root / STATE
    if not st.exists():  # first run: start from now, never flood the channel with the past
        st.write_text(json.dumps({"after": lines[-1]["seq"] if lines else 0}) + "\n")
        print("telegram: started at", lines[-1]["seq"] if lines else 0)
        return 0
    after = json.loads(st.read_text()).get("after", 0)
    for seq, text in posts(lines, after)[:MAX_PER_RUN]:
        if not send(token, chat, text):
            break
        after = seq
    st.write_text(json.dumps({"after": after}) + "\n")
    print("telegram: posted up to", after)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
