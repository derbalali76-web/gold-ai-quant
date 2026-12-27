"""Public Telegram channel @ai_quant_record — a professional market channel (owner 2026-12-24, mockups «نعم»):

- RESULT  every trade of the official record «صفقاتنا» (record-1.3, all assets, buys and sells) the moment it CLOSES,
          win or loss, as a chart card (entry zone, entry, exit, result before / after fees) with a short marketing
          caption and the live record's running count. Nothing is posted when a trade opens; nothing is chosen.
- DAILY   «السوق اليوم» every morning (from 07:00 Algiers), from the server's /channel/feed (Gemini + search).
- PRE     before a high-impact US release: what is expected and what a higher / lower number usually does.
- POST    after the release: the published number, gold's real move, what it may mean.
- MOVE    gold or bitcoin moved sharply: why.
- QUIET   a day with no closed trade: one short afternoon line on what the app is watching (no numbers).
- WEEK    a summary every Friday after the gold close; the pinned message explains the record.

Night (22:00–06:00 UTC) posts are sent silently. Runs after the record is written (record.sh). Needs the repository
secrets TELEGRAM_BOT_TOKEN and TELEGRAM_CHAT_ID; without them it does nothing. State: studies/telegram_state.json.
Chart cards need Pillow, arabic-reshaper and python-bidi and the Cairo fonts (the app's, from the checkout of
gold-ai-quant the workflow already makes); without them the result goes out as text.
"""
from __future__ import annotations

import json
import os
import sys
import urllib.parse
import urllib.request
import uuid
from datetime import datetime, timedelta, timezone
from pathlib import Path

FILES = {"b": "studies/our_trades_05.jsonl", "s": "studies/our_sells_06.jsonl"}
STATE = "studies/telegram_state.json"
LIVE_SINCE = "2026-12-24"
LINK = "https://github.com/derbalali76-web/ai-quant-ledger"
CHANNEL = "t.me/ai_quant_record"
FEED = os.environ.get("CHANNEL_FEED_URL", "https://gold-ai-quant.onrender.com/channel/feed")
# set when the app is public on Google Play (closed testing until then)
APP_LINK = os.environ.get("APP_LINK", "")
NAMES = {"XAU": "الذهب XAU/USD", "BTC": "بيتكوين BTC", "ETH": "إيثريوم ETH", "SOL": "سولانا SOL", "XRP": "ريبل XRP",
         "BNB": "BNB", "DOGE": "دوجكوين DOGE"}
ICON = {"XAU": "🟡", "BTC": "🟠", "ETH": "🔷", "SOL": "🟣", "XRP": "⚪", "BNB": "🟨", "DOGE": "🐕"}
BARS = {"XAU": "bars_H1.json", "BTC": "bars_BTC_H1.json", "ETH": "bars_ETH_H1.json", "SOL": "bars_SOL_H1.json",
        "XRP": "bars_XRP_H1.json", "BNB": "bars_BNB_H1.json", "DOGE": "bars_DOGE_H1.json"}
MAX_PER_RUN = 8
QUIET_HOUR = 14            # UTC: the quiet-day line
AR_MONTHS = ("يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو", "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر",
             "ديسمبر")
AR_DAYS = ("الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت", "الأحد")
DISCLAIMER = "⚠️ ليس نصيحة مالية. النتائج السابقة لا تضمن المستقبل."

PINNED = (
    "📌 ما هذه القناة؟\n\n"
    "هنا تُنشر كل صفقة يسجّلها «السجل العلني» لتحليل AI QUANT فور انتهائها: الرابحة والخاسرة، دون حذف أو "
    "اختيار. ومعها كل صباح «السوق اليوم»، وتنبيه قبل البيانات الاقتصادية المهمة وتحليل بعد صدورها.\n\n"
    "قواعد السجل ثابتة ومنشورة:\n"
    "• الهدف: 15$ في الذهب، و0.65% في العملات الرقمية\n"
    "• الخروج عند خسارة 5%، أو بسعر السوق بعد 48 ساعة تداول\n"
    "• النتائج تُعرض قبل الرسوم وبعدها\n\n"
    "كل سطر محفوظ في سجل لا يمكن تعديله (سلسلة hash) ويتحقق منه أي أحد:\n"
    f"{LINK}\n\n"
    "تحليل للمعلومة والبحث فقط، وليس نصيحة مالية. القرار قرارك."
)


# ---------------------------------------------------------------- numbers and words
def px(v) -> str:
    v = float(v)
    return f"{v:,.2f}" if v >= 10 else (f"{v:,.4f}" if v >= 1 else f"{v:,.6f}")


def pct(v) -> str:
    return ("+" if v >= 0 else "−") + f"{abs(v):.2f}%"


def fee_pct(asset: str, entry: float) -> float:
    return 2 / entry * 100 if asset == "XAU" else 0.15          # gold: 2 $ buy + sell; crypto: 0.15 % both sides


def _ts(s) -> datetime:
    t = datetime.fromisoformat(str(s).replace("Z", "+00:00"))
    return t if t.tzinfo else t.replace(tzinfo=timezone.utc)


def duration(d: dict) -> str:
    h = max(1, round((_ts(d["closed"]) - _ts(d["opened"])).total_seconds() / 3600))
    if h == 1:
        return "ساعة واحدة"
    if h == 2:
        return "ساعتين"
    if h <= 10:
        return f"{h} ساعات"
    if h < 24:
        return f"{h} ساعة"
    days = round(h / 24)
    return "يوم واحد" if days == 1 else ("يومين" if days == 2 else f"{days} أيام")


def date_ar(t: datetime) -> str:
    return f"{t.day} {AR_MONTHS[t.month - 1]} {t.year}"


def outcome(kind: str, d: dict) -> str:
    return "WIN" if kind == "WIN" else ("TIME" if d.get("why") == "time" else "LOSS")


def cta() -> str:
    if APP_LINK:
        return f"📲 تريد أن ترى المنطقة القادمة قبل أن تتحقق؟\nحمّل AI QUANT — تجربة مجانية 30 يوماً 👇\n{APP_LINK}"
    return "📲 AI QUANT قريباً على Google Play — تابع القناة لتصلك أول دعوة 🔔"


# ---------------------------------------------------------------- the record
def load(root: Path) -> list:
    """(key, side, kind, data, recorded_at) for the live trades that CLOSED, in the order they closed."""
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
            if str(d.get("opened", "")) < LIVE_SINCE or e.get("kind") not in ("WIN", "STOP"):
                continue
            out.append((f"{side}:{d['id']}:CLOSE", side, e["kind"], d, e.get("recorded_at", "")))
    out.sort(key=lambda t: t[4])
    return out


def tally(events: list, upto: int | None = None) -> tuple[int, int, float]:
    """(wins, not wins, sum after fees) of the live closed trades (the first [upto])."""
    ev = events[:upto] if upto is not None else events
    w = sum(1 for e in ev if e[2] == "WIN")
    net = sum(float(e[3]["pnl_pct"]) - fee_pct(e[3]["asset"], float(e[3]["entry"])) for e in ev)
    return w, len(ev) - w, net


def caption(side: str, kind: str, d: dict, t: tuple) -> str:
    a = d["asset"]
    name, p = NAMES.get(a, a), float(d["pnl_pct"])
    net = p - fee_pct(a, float(d["entry"]))
    o = outcome(kind, d)
    word = "شراء" if side == "b" else "بيع"
    w, l, s = t
    record = f"📈 السجل الحي منذ {LIVE_SINCE}: {w + l} صفقة — {w} ✅ و{l} ❌ · المجموع بعد الرسوم {pct(s)}"
    if o == "WIN":
        how = ("اشترينا من منطقة" if side == "b" else "بعنا من منطقة") + f" {px(d['entry'])} "
        how += f"وتحقق الهدف عند {px(d['exit'])} بعد {duration(d)} 🎯"
        lines = [f"✅ صفقة ناجحة — {name} ({word} رقم {d['id']})", "", how,
                 f"الربح: {pct(p)} · وبعد الرسوم {pct(net)}", "",
                 "📊 حدّد التطبيق المنطقة قبل أن يصلها السعر، ثم جاء الهدف.", "", record,
                 "كل الصفقات تُنشر هنا، الرابحة والخاسرة. لا نحذف شيئاً.", "", cta(), "", DISCLAIMER]
    else:
        head = (f"⌛ انتهت مدة الصفقة (48 ساعة) — {name} ({word} رقم {d['id']})" if o == "TIME"
                else f"❌ صفقة خاسرة — {name} ({word} رقم {d['id']})")
        why = ("أُغلقت بسعر السوق بعد 48 ساعة تداول كما تنص القاعدة." if o == "TIME"
               else "وصل السعر إلى حد الخروج (5%) كما تنص القاعدة.")
        lines = [head, "", f"الدخول {px(d['entry'])} · الخروج {px(d['exit'])} بعد {duration(d)}", why,
                 f"النتيجة: {pct(p)} · وبعد الرسوم {pct(net)}", "",
                 "الخسارة جزء من التداول. ننشر كل صفقة بصدق، ولهذا تستطيع أن تثق بالأرقام 💪", "", record, "",
                 cta(), "", DISCLAIMER]
    return "\n".join(lines)


def count_ar(n: int, o: str) -> str:
    word = {"WIN": ("ناجحتان", "ناجحة"), "LOSS": ("خاسرتان", "خاسرة"), "TIME": ("انتهت مدتهما", "انتهت مدتها")}[o]
    return f"صفقتان {word[0]}" if n == 2 else (f"{n} صفقات {word[1]}" if n <= 10 else f"{n} صفقة {word[1]}")


def group_caption(side: str, kind: str, ds: list, t: tuple) -> str:
    """2026-12-27 (owner «نعم»): trades of the same asset and direction that closed in the same hour with the same outcome
    are ONE message; every trade keeps its own number, prices and result. No sum of the group is shown."""
    if len(ds) == 1:
        return caption(side, kind, ds[0], t)
    a, o = ds[0]["asset"], outcome(kind, ds[0])
    w, l, s = t
    head = {"WIN": "✅", "LOSS": "❌", "TIME": "⌛"}[o]
    lines = [f"{head} {count_ar(len(ds), o)} — {NAMES.get(a, a)} ({'شراء' if side == 'b' else 'بيع'})", ""]
    for d in ds:
        p = float(d["pnl_pct"])
        lines.append(f"• رقم {d['id']}: دخول {px(d['entry'])}، خروج {px(d['exit'])} بعد {duration(d)}\n"
                     f"  النتيجة {pct(p)} · بعد الرسوم {pct(p - fee_pct(a, float(d['entry'])))}")
    why = {"WIN": "كل صفقة مسجّلة وحدها في السجل العلني، ووصلت إلى هدفها 🎯",
           "TIME": "أُغلقت بسعر السوق بعد 48 ساعة تداول كما تنص القاعدة.",
           "LOSS": "وصل السعر إلى حد الخروج (5%) كما تنص القاعدة."}[o]
    lines += ["", why, "",
              f"📈 السجل الحي منذ {LIVE_SINCE}: {w + l} صفقة — {w} ✅ و{l} ❌ · المجموع بعد الرسوم {pct(s)}",
              "كل الصفقات تُنشر هنا، الرابحة والخاسرة. لا نحذف شيئاً.", "", cta(), "", DISCLAIMER]
    return "\n".join(lines)


def groups(events: list, posted: set) -> list:
    """The trades not posted yet, those of one message together: same side, asset, outcome and closing hour."""
    out: dict = {}
    for e in events:
        if e[0] not in posted:
            _, side, kind, d, _ = e
            g = out.setdefault((side, d["asset"], outcome(kind, d), str(d["closed"])[:13]), [[]])
            if len(g[-1]) >= 5:                                     # a photo caption holds 1024 characters
                g.append([])
            g[-1].append(e)
    return [x for g in out.values() for x in g]


# ---------------------------------------------------------------- the chart card
GOLD, BG, GREEN, RED, DIM, GRID = (232, 190, 74), (13, 12, 10), (61, 220, 106), (255, 90, 90), (169, 163, 154), (42, 39, 34)


def _fonts_dir() -> Path | None:
    c = [os.environ.get("AQ_FONTS", ""),
         os.path.join(os.environ.get("RUNNER_TEMP", "/nonexistent"), "gq/android/app/src/main/res/font"),
         str(Path(__file__).resolve().parent.parent / "android/app/src/main/res/font")]
    for p in c:
        if p and (Path(p) / "cairo_bold.ttf").exists():
            return Path(p)
    return None


def card(side: str, kind: str, d: dict, bars: list, out: Path, more: tuple = ()) -> bool:
    """The result card (1080×1080 PNG). False when anything needed is missing — the caption then goes as text.
    [more]: the other trades of the same message, drawn on the same chart."""
    ds = sorted([d, *more], key=lambda x: str(x["opened"]))
    d = ds[0]
    fd = _fonts_dir()
    try:
        from PIL import Image, ImageDraw, ImageFont
        import arabic_reshaper
        from bidi.algorithm import get_display
    except Exception:  # noqa: BLE001
        return False
    if fd is None:
        return False
    t0, t1 = _ts(d["opened"]), max(_ts(x["closed"]) for x in ds)
    w = [b for b in bars if t0 - timedelta(hours=14) <= _ts(b[0]) <= t1 + timedelta(hours=4)]
    if len(w) < 5:
        return False
    w = w[-80:]
    entry, exitp, a = float(d["entry"]), float(d["exit"]), d["asset"]
    o = outcome(kind, d)
    col = GREEN if o == "WIN" else (DIM if o == "TIME" else RED)
    W = 1080
    im = Image.new("RGB", (W, W), BG)
    dr = ImageDraw.Draw(im)
    from PIL import features
    raqm = features.check("raqm")               # real Arabic shaping; else reshaped forms (some glyphs may be missing)
    eng = ImageFont.Layout.RAQM if raqm else ImageFont.Layout.BASIC
    F = lambda n, wt="bold": ImageFont.truetype(str(fd / f"cairo_{wt}.ttf"), n, layout_engine=eng)  # noqa: E731

    def txt(x, y, s, n, c, wt="bold", anchor="ra"):
        if raqm:
            rtl = any("\u0600" <= ch <= "\u06ff" for ch in s)
            dr.text((x, y), s, font=F(n, wt), fill=c, anchor=anchor, direction="rtl" if rtl else None)
        else:
            dr.text((x, y), get_display(arabic_reshaper.reshape(s)), font=F(n, wt), fill=c, anchor=anchor)

    # chart area
    L, R, T, B = 80, 860, 165, 805
    zone_w = entry * 0.0012                       # the entry zone drawn around the recorded entry price
    zlo, zhi = (entry - zone_w, entry) if side == "b" else (entry, entry + zone_w)
    pts = [float(x[k]) for x in ds for k in ("entry", "exit")]
    lo = min(min(float(b[3]) for b in w), zlo, *pts)
    hi = max(max(float(b[2]) for b in w), zhi, *pts)
    pad = (hi - lo) * 0.08 or entry * 0.002
    lo, hi = lo - pad, hi + pad
    Y = lambda v: B - (v - lo) / (hi - lo) * (B - T)  # noqa: E731
    n = len(w)
    step = (R - L) / n
    X = lambda i: L + step * (i + 0.5)  # noqa: E731
    # grid + price labels
    for k in range(6):
        v = lo + (hi - lo) * k / 5
        dr.line((L, Y(v), R, Y(v)), fill=GRID, width=1)
        dr.text((L - 10, Y(v)), px(v), font=F(15, "semibold"), fill=DIM, anchor="rm")
    i0 = next((i for i, b in enumerate(w) if _ts(b[0]) + timedelta(hours=1) > t0), 0)
    i1 = next((i for i, b in enumerate(w) if _ts(b[0]) + timedelta(hours=1) >= t1), n - 1)
    # trade span shading, entry zone
    over = Image.new("RGBA", (W, W), (0, 0, 0, 0))
    od = ImageDraw.Draw(over)
    od.rectangle((X(i0) - step / 2, T - 10, X(i1) + step / 2, B + 10), fill=(255, 255, 255, 14))
    zc = GREEN if side == "b" else RED
    od.rectangle((L, Y(zhi), R, Y(zlo)), fill=zc + (36,))
    im.paste(Image.alpha_composite(im.convert("RGBA"), over).convert("RGB"))
    dr = ImageDraw.Draw(im)
    # candles
    bw = max(3, step * 0.62)
    for i, b in enumerate(w):
        o_, h_, l_, c_ = (float(v) for v in b[1:5])
        cc = GREEN if c_ >= o_ else RED
        dr.line((X(i), Y(h_), X(i), Y(l_)), fill=cc, width=2)
        y1, y2 = sorted((Y(o_), Y(c_)))
        dr.rectangle((X(i) - bw / 2, y1, X(i) + bw / 2, max(y2, y1 + 2)), fill=cc)
    # entry line, exit line (dashed), arrow, markers
    dr.line((L, Y(entry), R, Y(entry)), fill=zc, width=3)
    for x in range(L, R, 18):
        dr.line((x, Y(exitp), min(x + 10, R), Y(exitp)), fill=GOLD, width=3)
    dr.line((X(i0), Y(entry), X(i1), Y(exitp)), fill=GOLD, width=4)
    for (x, y, c) in ((X(i0), Y(entry), zc), (X(i1), Y(exitp), GOLD)):
        dr.ellipse((x - 11, y - 11, x + 11, y + 11), fill=c, outline=(255, 255, 255), width=3)
    for x in ds[1:]:                              # the other trades of this message
        en, ex, a0, a1 = float(x["entry"]), float(x["exit"]), _ts(x["opened"]), _ts(x["closed"])
        k0 = next((i for i, b in enumerate(w) if _ts(b[0]) + timedelta(hours=1) > a0), 0)
        k1 = next((i for i, b in enumerate(w) if _ts(b[0]) + timedelta(hours=1) >= a1), n - 1)
        dr.line((X(k0), Y(en), X(k1), Y(ex)), fill=GOLD, width=3)
        for (xx, yy, cc) in ((X(k0), Y(en), zc), (X(k1), Y(ex), GOLD)):
            dr.ellipse((xx - 9, yy - 9, xx + 9, yy + 9), fill=cc, outline=(255, 255, 255), width=2)
    # time labels
    for i, b in enumerate(w):
        tb = _ts(b[0])
        if tb.hour % 6 == 0:
            dr.text((X(i), B + 22), tb.strftime("%H:%M"), font=F(15, "semibold"), fill=DIM, anchor="ma")
    dr.text((R, B + 48), "UTC", font=F(13, "semibold"), fill=DIM, anchor="ra")
    # right labels
    txt(1045, Y(entry) - 16, f"دخول {px(entry)}", 20, zc)
    txt(1045, Y(exitp) - 16, f"خروج {px(exitp)}", 20, GOLD)
    txt(1045, (Y(zlo) if side == "b" else Y(zhi)) + (4 if side == "b" else -34),
        "منطقة الشراء" if side == "b" else "منطقة البيع", 18, zc, "semibold")
    # header
    txt(1030, 26, f"{NAMES.get(a, a)} — {'شراء' if side == 'b' else 'بيع'}", 44, (255, 255, 255), "black")
    txt(1030, 92, "سجل AI QUANT العلني · " + (f"صفقة رقم {d['id']}" if len(ds) == 1 else ("الصفقتان " if len(ds) == 2 else "الصفقات ") + " و".join(str(x["id"]) for x in ds))
        + f" · {date_ar(t1)}", 22, DIM, "semibold")
    bg = {"WIN": (19, 36, 26), "LOSS": (40, 18, 18), "TIME": (30, 29, 27)}[o]
    dr.rounded_rectangle((50, 30, 330, 125), 18, fill=bg, outline=col, width=3)
    txt(190, 32, {"WIN": "ربح", "LOSS": "خسارة", "TIME": "انتهت 48 ساعة"}[o], 34 if o != "TIME" else 26, col,
        "black", "ma")
    if len(ds) == 1:
        dr.text((190, 88), pct(float(d["pnl_pct"])), font=F(24, "black"), fill=col, anchor="ma")
    else:
        txt(190, 84, "صفقتان" if len(ds) == 2 else f"{len(ds)} صفقات", 24, col, "black", "ma")
    # footer
    dr.line((50, 870, 1030, 870), fill=GRID, width=2)
    net = float(d["pnl_pct"]) - fee_pct(a, entry)
    cells = ((890, "الدخول", px(entry), (255, 255, 255)), (660, "الخروج", px(exitp), GOLD),
             (430, "المدة", duration(d), (255, 255, 255)),
             (190, "بعد الرسوم", pct(net), GREEN if net >= 0 else RED))
    if len(ds) > 1:                               # each trade's own result after fees, never a sum
        txt(1030, 830, "النتيجة بعد الرسوم", 19, DIM, "semibold")
        nets = [float(x["pnl_pct"]) - fee_pct(a, float(x["entry"])) for x in ds]
        wd = 980 / len(ds)
        cells = tuple((1030 - wd * (k + 0.5), f"رقم {x['id']}", pct(v), GREEN if v >= 0 else RED)
                      for k, (x, v) in enumerate(zip(ds, nets)))
    for xc, label, val, c in cells:
        txt(xc, 885, label, 22, DIM, "semibold", "ma")
        txt(xc, 922, val, 30, c, "black", "ma")
    txt(1030, 1028, "كل الصفقات تُنشر، الرابحة والخاسرة · ليس نصيحة مالية", 19, DIM, "semibold")
    dr.text((50, 1030), CHANNEL, font=F(19, "semibold"), fill=GOLD)
    im.save(out)
    return True


def bars_of(root: Path, a: str) -> list:
    p = root / BARS.get(a, "")
    try:
        return json.loads(p.read_text()) if p.is_file() else []
    except Exception:  # noqa: BLE001
        return []


# ---------------------------------------------------------------- market posts (from the server's feed)
def _src(n: dict) -> str:
    s = [x.get("title", "") for x in (n.get("sources") or [])[:2] if x.get("title")]
    return ("\n🔎 المصادر: " + " · ".join(s)) if s else ""


def daily_text(n: dict, now: datetime, only: tuple = ("XAU", "BTC", "ETH", "SOL", "XRP", "BNB", "DOGE")) -> str:
    lines = [f"☀️ السوق اليوم — {AR_DAYS[now.weekday()]} {date_ar(now)}", "", n.get("mood", ""), ""]
    for a in only:
        x = (n.get("assets") or {}).get(a)
        if not x or not x.get("line"):
            continue
        p = f" {px(x['price'])}$" if x.get("price") else ""
        ch = f" ({pct(x['change_24h_pct'])} في 24 ساعة)" if x.get("change_24h_pct") is not None else ""
        closed = " · السوق مغلق" if x.get("closed") else ""
        lines.append(f"{ICON.get(a, '•')} {NAMES.get(a, a)}{p}{ch}{closed}\n{x['line']}")
    if n.get("today"):
        lines += ["", f"📅 ما يجب مراقبته اليوم:\n{n['today']}"]
    lines += ["", "🔔 المناطق الدقيقة والتنبيهات لحظة ظهورها في التطبيق.", cta(), "", DISCLAIMER]
    return "\n".join(lines) + _src(n)


def pre_text(n: dict) -> str:
    t = _ts(n["time_utc"])
    alg = t + timedelta(hours=1)
    lines = [f"⏰ بعد قليل: {event_ar(n)}", f"🕐 الساعة {t:%H:%M} بتوقيت غرينتش ({alg:%H:%M} بتوقيت الجزائر)", "",
             n.get("what", "")]
    fp = [f"المتوقع: {n['forecast']}" if n.get("forecast") else "", f"السابق: {n['previous']}" if n.get("previous") else ""]
    if any(fp):
        lines += ["", "📊 " + " · ".join(x for x in fp if x)]
    lines += ["", f"🎯 {n.get('expect', '')}", "", f"⬆️ إذا جاء الرقم أعلى: {n.get('if_higher', '')}",
              f"⬇️ إذا جاء أقل: {n.get('if_lower', '')}", "",
              "⚠️ وقت صدور البيانات تتحرك الأسعار بسرعة وقد تتسع الفروق. تابعونا للتحليل بعد الصدور.", "", DISCLAIMER]
    return "\n".join(lines) + _src(n)


def post_text(n: dict) -> str:
    lines = [f"📢 صدرت الآن: {event_ar(n)}", ""]
    nums = [f"الفعلي: {n['actual']}" if n.get("actual") else "", f"المتوقع: {n['forecast']}" if n.get("forecast") else "",
            f"السابق: {n['previous']}" if n.get("previous") else ""]
    if any(nums):
        lines.append("📊 " + " · ".join(x for x in nums if x))
    lines += [f"🧭 {n.get('verdict', '')}", ""]
    mv = n.get("gold_move") or {}
    if mv.get("change_usd") is not None:
        lines.append(f"🟡 الذهب منذ الصدور: {'+' if mv['change_usd'] >= 0 else '−'}{abs(mv['change_usd']):.2f}$ "
                     f"({pct(mv['change_pct'])}) — الآن {px(mv['price_now'])}")
    lines += [f"📉📈 {n.get('reaction', '')}", "", f"🔭 {n.get('impact', '')}", "", cta(), "", DISCLAIMER]
    return "\n".join(lines) + _src(n)


def move_text(n: dict) -> str:
    a = n.get("asset", "XAU")
    arrow = "🚀" if n.get("state") == "MOVE_UP" else "🔻"
    mp = f" ({pct(n['move_pct'])} في ساعة)" if n.get("move_pct") is not None else ""
    lines = [f"{arrow} {n.get('title') or NAMES.get(a, a)}", f"{NAMES.get(a, a)} الآن {px(n['price'])}{mp}" if n.get("price") else "",
             "", n.get("why", "")]
    if n.get("expect"):
        lines += ["", f"🔭 {n['expect']}"]
    lines += ["", cta(), "", DISCLAIMER]
    return "\n".join(x for x in lines if x is not None) + _src(n)


def note_text(n: dict, now: datetime, fb: bool = False) -> str | None:
    k = n.get("kind")
    try:
        if k == "daily":
            return daily_text(n, now, FB_ASSETS) if fb else daily_text(n, now)
        if k == "move" and fb and n.get("asset") not in FB_ASSETS:
            return None
        if k == "pre":
            return pre_text(n)
        if k == "post":
            return post_text(n)
        if k == "move":
            return move_text(n)
    except Exception:  # noqa: BLE001
        return None
    return None


def fetch_feed() -> list:
    try:
        with urllib.request.urlopen(FEED, timeout=150) as r:
            return (json.loads(r.read().decode()) or {}).get("items") or []
    except Exception as exc:  # noqa: BLE001
        print("telegram: feed", type(exc).__name__)
        return []


def quiet_text(root: Path) -> str | None:
    """A day with no closed trade: what the app is watching now (no levels — those are for the app)."""
    try:
        s = json.loads((root / "decision/state.json").read_text())["assets"]
    except Exception:  # noqa: BLE001
        return None
    watch = []
    for a in ("XAU", "BTC", "ETH", "SOL"):
        x = s.get(a) or {}
        act = ((x.get("actions") or {}).get("cash") or {}).get("advice", "")
        likely = ((x.get("scenario") or {}).get("hours") or {}).get("likely")
        if act == "WAIT_BUY_LOWER" or likely == "DOWN":
            watch.append(f"{ICON[a]} {NAMES[a]}: يراقب التطبيق منطقة شراء أدنى من السعر الحالي")
        elif likely == "UP":
            watch.append(f"{ICON[a]} {NAMES[a]}: ميل للصعود، والتطبيق يراقب أقرب منطقة دخول")
    if not watch:
        return None
    return "\n".join(["📍 ماذا يراقب التطبيق الآن؟", ""] + watch[:3] +
                     ["", "🔔 لحظة دخول السعر المنطقة يصل التنبيه في التطبيق، والنتيجة تُنشر هنا ربحاً كانت أو خسارة.",
                      "", DISCLAIMER])


# ---------------------------------------------------------------- TikTok drafts (owner 2026-12-24)
# Every result also becomes a vertical video (1080×1920, 13 s, royalty-free music made here) with a TikTok caption and
# hashtags, sent to the owner's PRIVATE drafts channel (found by the bot: the private channel it was added to). The owner
# posts it on TikTok with a trending sound (automatic TikTok posting needs TikTok's app audit; until then posts are private).
TAGS = {"XAU": "#الذهب #تداول_الذهب #XAUUSD #سعر_الذهب #gold", "BTC": "#بيتكوين #البيتكوين #BTC #bitcoin",
        "ETH": "#إيثريوم #ETH #ethereum", "SOL": "#سولانا #SOL #solana", "XRP": "#ريبل #XRP",
        "BNB": "#BNB #بينانس", "DOGE": "#دوجكوين #DOGE"}
COMMON = ["#تداول", "#فوركس", "#عملات_رقمية", "#trading", "#forex", "#crypto", "#تحليل_فني", "#استثمار"]


def tiktok_caption(side: str, kind: str, d: dict, n: int) -> str:
    a, p = d["asset"], float(d["pnl_pct"])
    o = outcome(kind, d)
    name = NAMES.get(a, a).split(" ")[0]
    if o == "WIN":
        head = f"✅ صفقة {name} ناجحة {pct(p)} في {duration(d)} 🎯"
    elif o == "TIME":
        head = f"⌛ صفقة {name} انتهت مدتها: {pct(p)}"
    else:
        head = f"❌ صفقة {name} خاسرة {pct(p)} — ننشر الخسائر أيضاً"
    k = n % len(COMMON)
    tags = " ".join([TAGS.get(a, "")] + (COMMON[k:] + COMMON[:k])[:5])
    return (f"{head}\nكل صفقات السجل العلني تُنشر، الرابحة والخاسرة.\n📲 القناة على تلغرام: ai_quant_record\n"
            f"ليس نصيحة مالية.\n\n{tags}")


def music(path: Path, dur: float = 13.0) -> bool:
    """A soft royalty-free loop made here (pad chords + kick + hat), no outside file, no rights to clear."""
    try:
        import numpy as np
        import wave
    except Exception:  # noqa: BLE001
        return False
    sr = 44100
    t = np.arange(int(sr * dur)) / sr
    chords = [[220, 277.18, 329.63], [196, 246.94, 293.66], [174.61, 220, 261.63], [196, 246.94, 293.66]] * 2
    y = np.zeros_like(t)
    seg = dur / len(chords)
    for k, ch in enumerate(chords):
        m = (t >= k * seg) & (t < (k + 1) * seg)
        tt = t[m] - k * seg
        env = np.minimum(1, tt / 0.3) * np.minimum(1, (seg - tt) / 0.3)
        for f in ch:
            y[m] += (np.sin(2 * np.pi * f * tt) * 0.12 + np.sin(4 * np.pi * f * tt) * 0.03) * env
    for b in np.arange(0, dur, 0.5):
        m = (t >= b) & (t < b + 0.25)
        tt = t[m] - b
        y[m] += np.sin(2 * np.pi * (50 + 80 * np.exp(-tt * 30)) * tt) * np.exp(-tt * 12) * 0.5
    rng = np.random.default_rng(1)
    for b in np.arange(0.25, dur, 0.5):
        m = (t >= b) & (t < b + 0.05)
        y[m] += rng.normal(0, 1, int(m.sum())) * np.exp(-(t[m] - b) * 80) * 0.05
    y *= np.minimum(1, t / 1) * np.minimum(1, (dur - t) / 1.5)
    y = y / (np.abs(y).max() or 1) * 0.6
    with wave.open(str(path), "wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(sr)
        w.writeframes((y * 32767).astype(np.int16).tobytes())
    return True


def video(side: str, kind: str, d: dict, bars: list, out: Path) -> bool:
    """The TikTok video of a result: the chart builds up, the entry, the arrow to the exit, the result."""
    import shutil
    import subprocess
    fd = _fonts_dir()
    if fd is None or not shutil.which("ffmpeg"):
        return False
    try:
        from PIL import Image, ImageDraw, ImageFont, features
    except Exception:  # noqa: BLE001
        return False
    if not features.check("raqm"):
        return False
    t0, t1 = _ts(d["opened"]), _ts(d["closed"])
    w = [b for b in bars if t0 - timedelta(hours=14) <= _ts(b[0]) <= t1 + timedelta(hours=3)][-60:]
    if len(w) < 5:
        return False
    W, H, FPS = 1080, 1920, 30
    WHITE = (255, 255, 255)
    F = lambda n, wt="bold": ImageFont.truetype(str(fd / f"cairo_{wt}.ttf"), n, layout_engine=ImageFont.Layout.RAQM)  # noqa: E731

    def txt(dr, xy, s, n, c, wt="bold", anchor="ma"):
        rtl = any("\u0600" <= ch <= "\u06ff" for ch in s)
        dr.text(xy, s, font=F(n, wt), fill=c, anchor=anchor, direction="rtl" if rtl else None)

    ease = lambda x: 1 - (1 - max(0.0, min(1.0, x))) ** 3  # noqa: E731
    entry, exitp, a = float(d["entry"]), float(d["exit"]), d["asset"]
    o = outcome(kind, d)
    col = GREEN if o == "WIN" else (DIM if o == "TIME" else RED)
    zc = GREEN if side == "b" else RED
    L, R, TOP, B = 90, 990, 520, 1380
    zw = entry * 0.0012
    zlo, zhi = (entry - zw, entry) if side == "b" else (entry, entry + zw)
    lo = min(min(float(b[3]) for b in w), zlo, exitp)
    hi = max(max(float(b[2]) for b in w), zhi, exitp)
    pad = (hi - lo) * 0.08 or entry * 0.002
    lo, hi = lo - pad, hi + pad
    Y = lambda v: B - (v - lo) / (hi - lo) * (B - TOP)  # noqa: E731
    n = len(w)
    step = (R - L) / n
    X = lambda i: L + step * (i + 0.5)  # noqa: E731
    i0 = next((i for i, b in enumerate(w) if _ts(b[0]) + timedelta(hours=1) > t0), 0)
    i1 = next((i for i, b in enumerate(w) if _ts(b[0]) + timedelta(hours=1) >= t1), n - 1)
    net = float(d["pnl_pct"]) - fee_pct(a, entry)
    base = Image.new("RGB", (W, H), BG)
    bd = ImageDraw.Draw(base)
    txt(bd, (W // 2, 150), NAMES.get(a, a), 70, WHITE, "black")
    txt(bd, (W // 2, 250), f"صفقة {'شراء' if side == 'b' else 'بيع'} رقم {d['id']} · {date_ar(t1)}", 34, DIM, "semibold")
    txt(bd, (W // 2, 320), "من السجل العلني لـ AI QUANT", 32, GOLD, "semibold")
    for k in range(6):
        v = lo + (hi - lo) * k / 5
        bd.line((L, Y(v), R, Y(v)), fill=GRID, width=1)
    txt(bd, (W // 2, 1840), CHANNEL, 34, GOLD, "semibold")
    raw = out.with_suffix(".raw.mp4")
    p = subprocess.Popen(["ffmpeg", "-y", "-loglevel", "error", "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", f"{W}x{H}",
                          "-r", str(FPS), "-i", "-", "-c:v", "libx264", "-preset", "veryfast", "-crf", "21",
                          "-pix_fmt", "yuv420p", str(raw)], stdin=subprocess.PIPE)
    bw = max(4, step * 0.62)
    for f in range(FPS * 13):
        t = f / FPS
        if t < 4:
            shown = int(ease(t / 4) * (i0 + 1))
        elif t < 5.5:
            shown = i0 + 1
        else:
            shown = min(n, i0 + 1 + int(ease((t - 5.5) / 2.5) * (i1 - i0)) + (int((t - 9) * 4) if t > 9 else 0))
        im = base.copy()
        if t >= 3.2:
            ov = Image.new("RGBA", (W, H), (0, 0, 0, 0))
            ImageDraw.Draw(ov).rectangle((L, Y(zhi), R, Y(zlo)), fill=zc + (int(40 * ease((t - 3.2) / 0.6)),))
            im = Image.alpha_composite(im.convert("RGBA"), ov).convert("RGB")
        dr = ImageDraw.Draw(im)
        if t >= 3.2:
            dr.line((L, Y(entry), R, Y(entry)), fill=zc, width=4)
            txt(dr, (R, Y(entry) + (12 if side == "b" else -52)),
                ("منطقة الشراء " if side == "b" else "منطقة البيع ") + px(entry), 32, zc, "bold", "ra")
        for i, b in enumerate(w[:shown]):
            o_, h_, l_, c_ = (float(v) for v in b[1:5])
            cc = GREEN if c_ >= o_ else RED
            dr.line((X(i), Y(h_), X(i), Y(l_)), fill=cc, width=3)
            y1, y2 = sorted((Y(o_), Y(c_)))
            dr.rectangle((X(i) - bw / 2, y1, X(i) + bw / 2, max(y2, y1 + 3)), fill=cc)
        if 4 <= t < 5.5:
            txt(dr, (W // 2, 420), "السعر يصل إلى المنطقة...", 44, zc, "black")
        if t >= 4:
            r = 14 + 6 * (1 - ease((t - 4) / 0.4))
            dr.ellipse((X(i0) - r, Y(entry) - r, X(i0) + r, Y(entry) + r), fill=zc, outline=WHITE, width=4)
        if t >= 5.5:
            k = ease((t - 5.5) / 2.5)
            dr.line((X(i0), Y(entry), X(i0) + (X(i1) - X(i0)) * k, Y(entry) + (Y(exitp) - Y(entry)) * k), fill=GOLD, width=6)
            if t < 8:
                txt(dr, (W // 2, 420), "الصفقة مفتوحة...", 44, GOLD, "black")
        if t >= 8:
            for x in range(L, R, 22):
                dr.line((x, Y(exitp), min(x + 12, R), Y(exitp)), fill=GOLD, width=4)
            dr.ellipse((X(i1) - 16, Y(exitp) - 16, X(i1) + 16, Y(exitp) + 16), fill=GOLD, outline=WHITE, width=4)
            lab = "خروج " + px(exitp)
            ly = Y(exitp) + (-56 if side == "b" else 14)
            bb = dr.textbbox((L, ly), lab, font=F(32), anchor="la", direction="rtl")
            dr.rounded_rectangle((bb[0] - 8, bb[1] - 6, bb[2] + 8, bb[3] + 6), 8, fill=BG)
            txt(dr, (L, ly), lab, 32, GOLD, "bold", "la")
        if t >= 8.2:
            s_ = ease((t - 8.2) / 0.5)
            dr.rounded_rectangle((W // 2 - int(330 * s_), 1440, W // 2 + int(330 * s_), 1640), 30,
                                 fill={"WIN": (19, 36, 26), "LOSS": (40, 18, 18), "TIME": (30, 29, 27)}[o],
                                 outline=col, width=5)
            if s_ > 0.9:
                lab = {"WIN": "ربح", "LOSS": "خسارة", "TIME": "انتهت 48 ساعة"}[o]
                txt(dr, (W // 2, 1455), f"{lab}  {pct(float(d['pnl_pct']))}", 64 if o != "TIME" else 52, col, "black")
                txt(dr, (W // 2, 1560), f"بعد الرسوم {pct(net)} · المدة {duration(d)}", 34, WHITE, "semibold")
        if t >= 10:
            txt(dr, (W // 2, 1690), "كل الصفقات تُنشر، الرابحة والخاسرة", 40, WHITE, "bold")
            txt(dr, (W // 2, 1755), "ليس نصيحة مالية", 30, DIM, "semibold")
        p.stdin.write(im.tobytes())
    p.stdin.close()
    if p.wait() != 0:
        return False
    wav = out.with_suffix(".wav")
    if music(wav):
        ok = subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", str(raw), "-i", str(wav), "-c:v", "copy",
                             "-c:a", "aac", "-b:a", "128k", "-shortest", "-movflags", "+faststart", str(out)]).returncode == 0
        wav.unlink(missing_ok=True)
        if ok:
            raw.unlink(missing_ok=True)
            return True
    raw.replace(out)
    return True


EDU_TAGS = {"XAU": "#الذهب #سعر_الذهب #أخبار_اقتصادية #اقتصاد #تعلم_التداول #gold #XAUUSD",
            "BTC": "#بيتكوين #العملات_الرقمية #أخبار_الكريبتو #تعلم_التداول #bitcoin #crypto #BTC"}
EDU_TAGS.update({"ETH": "#إيثريوم #العملات_الرقمية #أخبار_الكريبتو #ethereum #crypto #ETH",
                 "SOL": "#سولانا #العملات_الرقمية #أخبار_الكريبتو #solana #crypto #SOL",
                 "XRP": "#ريبل #العملات_الرقمية #أخبار_الكريبتو #XRP #crypto",
                 "BNB": "#BNB #بينانس #العملات_الرقمية #أخبار_الكريبتو #crypto",
                 "DOGE": "#دوجكوين #العملات_الرقمية #أخبار_الكريبتو #dogecoin #crypto"})
EDU_NAME = {"XAU": "الذهب", "BTC": "البيتكوين", "ETH": "الإيثريوم", "SOL": "سولانا", "XRP": "الريبل", "BNB": "BNB",
            "DOGE": "الدوجكوين"}
EDU_ASSETS = ("XAU", "BTC")          # owner 2026-12-25: gold and crypto news videos (no results, no links)
EDU_ROTATE = ("ETH", "SOL", "XRP", "BNB", "DOGE")   # + one of these each day, in turn
NEWS_TAGS = "#أخبار_اقتصادية #الذهب #الدولار #الفيدرالي #اقتصاد #gold #news"


EVENT_AR = {"unemployment claims": "طلبات إعانة البطالة", "non-farm employment change": "الوظائف غير الزراعية",
            "nonfarm payrolls": "الوظائف غير الزراعية", "unemployment rate": "معدل البطالة", "cpi m/m": "التضخم الشهري",
            "cpi y/y": "التضخم السنوي", "core cpi m/m": "التضخم الأساسي", "ppi m/m": "أسعار المنتجين",
            "core ppi m/m": "أسعار المنتجين الأساسية", "core pce price index m/m": "مؤشر نفقات الاستهلاك الأساسي",
            "pce price index m/m": "مؤشر نفقات الاستهلاك", "federal funds rate": "قرار الفائدة الأمريكية",
            "fomc statement": "بيان الفيدرالي", "fomc press conference": "مؤتمر رئيس الفيدرالي",
            "fomc meeting minutes": "محضر اجتماع الفيدرالي", "advance gdp q/q": "الناتج المحلي (القراءة الأولى)",
            "prelim gdp q/q": "الناتج المحلي (القراءة الثانية)", "final gdp q/q": "الناتج المحلي (القراءة النهائية)",
            "retail sales m/m": "مبيعات التجزئة", "core retail sales m/m": "مبيعات التجزئة الأساسية",
            "ism manufacturing pmi": "مؤشر مديري المشتريات الصناعي", "ism services pmi": "مؤشر مديري المشتريات الخدمي",
            "jolts job openings": "فرص العمل JOLTS", "adp non-farm employment change": "توظيف القطاع الخاص ADP",
            "average hourly earnings m/m": "متوسط الأجر بالساعة", "cb consumer confidence": "ثقة المستهلك",
            "prelim uom consumer sentiment": "ثقة المستهلك (ميشيغان)", "durable goods orders m/m": "طلبيات السلع المعمرة"}


def event_ar(n: dict) -> str:
    """The release's Arabic name: the server's (Gemini) first, else a known name, else the calendar's English."""
    en = str(n.get("event", ""))
    return str(n.get("event_ar") or EVENT_AR.get(en.strip().lower()) or en)


def news_caption(n: dict) -> str:
    return (f"صدر الآن: {event_ar(n)} 📢\n{n.get('verdict', '')}\n"
            "محتوى إخباري وليس نصيحة مالية.\n\n" + NEWS_TAGS)


def edu_caption(n: dict, now: datetime, a: str = "XAU") -> str:
    icon = "🟡" if a == "XAU" else "🟠"
    return (f"لماذا يتحرك {EDU_NAME[a]} اليوم؟ ({AR_DAYS[now.weekday()]} {date_ar(now)}) {icon}\n"
            f"{(n.get('assets') or {}).get(a, {}).get('line', '')}\n"
            "محتوى تعليمي وإخباري وليس نصيحة مالية.\n\n" + EDU_TAGS[a])


def _wrap(draw, text: str, font, width: int) -> list:
    words, lines, cur = str(text).split(), [], ""
    for w in words:
        t = (cur + " " + w).strip()
        if draw.textlength(t, font=font, direction="rtl") <= width or not cur:
            cur = t
        else:
            lines.append(cur)
            cur = w
    if cur:
        lines.append(cur)
    return lines


def edu_video(n: dict, bars: list, out: Path, now: datetime, a: str = "XAU", title: str | None = None,
              blocks: list | None = None) -> bool:
    """«لماذا يتحرك الذهب اليوم؟» — 15 s vertical: the last 2 days of gold build up, then the morning note's mood, gold's
    line and what to watch, written in; royalty-free music made here. No trade, no result, no link."""
    import shutil
    import subprocess
    fd = _fonts_dir()
    if fd is None or not shutil.which("ffmpeg"):
        return False
    from PIL import Image, ImageDraw, ImageFont, features
    if not features.check("raqm"):
        return False
    w = [b for b in bars if _ts(b[0]) >= now - timedelta(hours=48)][-48:]
    if len(w) < 8:
        return False
    W, H, FPS, DUR = 1080, 1920, 30, 15
    WHITE = (255, 255, 255)
    F = lambda k, wt="bold": ImageFont.truetype(str(fd / f"cairo_{wt}.ttf"), k, layout_engine=ImageFont.Layout.RAQM)  # noqa: E731
    ease = lambda x: 1 - (1 - max(0.0, min(1.0, x))) ** 3  # noqa: E731

    def txt(dr, xy, s_, k, c, wt="bold", anchor="ma"):
        rtl = any("\u0600" <= ch <= "\u06ff" for ch in s_)
        dr.text(xy, s_, font=F(k, wt), fill=c, anchor=anchor, direction="rtl" if rtl else None)

    L, R, TOP, B = 90, 990, 330, 900
    lo, hi = min(float(b[3]) for b in w), max(float(b[2]) for b in w)
    pad = (hi - lo) * 0.08 or 1
    lo, hi = lo - pad, hi + pad
    Y = lambda v: B - (v - lo) / (hi - lo) * (B - TOP)  # noqa: E731
    step = (R - L) / len(w)
    X = lambda i: L + step * (i + 0.5)  # noqa: E731
    base = Image.new("RGB", (W, H), BG)
    bd = ImageDraw.Draw(base)
    head = title or f"لماذا يتحرك {EDU_NAME[a]} اليوم؟"
    txt(bd, (W // 2, 110), head, 66 if len(head) < 26 else 50, GOLD, "black")
    txt(bd, (W // 2, 215), f"{AR_DAYS[now.weekday()]} {date_ar(now)} · آخر يومين على شارت الساعة", 32, DIM, "semibold")
    for k in range(6):
        v = lo + (hi - lo) * k / 5
        bd.line((L, Y(v), R, Y(v)), fill=GRID, width=1)
        bd.text((L - 8, Y(v)), px(v), font=F(20, "semibold"), fill=DIM, anchor="rm")
    x = (n.get("assets") or {}).get(a) or {}
    if blocks is None:
        blocks = [("المزاج العام", n.get("mood", "")), (EDU_NAME[a], x.get("line", "")),
                  ("ما يجب مراقبته", n.get("today", ""))]
    body = []
    for head, t in blocks:
        if t:
            body.append((head, _wrap(bd, t, F(36, "semibold"), 900)[:4]))
    txt(bd, (W // 2, 1850), "محتوى تعليمي وليس نصيحة مالية", 30, DIM, "semibold")
    raw = out.with_suffix(".raw.mp4")
    p = subprocess.Popen(["ffmpeg", "-y", "-loglevel", "error", "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", f"{W}x{H}",
                          "-r", str(FPS), "-i", "-", "-c:v", "libx264", "-preset", "veryfast", "-crf", "21",
                          "-pix_fmt", "yuv420p", str(raw)], stdin=subprocess.PIPE)
    bw = max(4, step * 0.62)
    for f in range(FPS * DUR):
        t = f / FPS
        im = base.copy()
        dr = ImageDraw.Draw(im)
        shown = int(ease(t / 4) * len(w))
        for i, b in enumerate(w[:shown]):
            o_, h_, l_, c_ = (float(v) for v in b[1:5])
            cc = GREEN if c_ >= o_ else RED
            dr.line((X(i), Y(h_), X(i), Y(l_)), fill=cc, width=3)
            y1, y2 = sorted((Y(o_), Y(c_)))
            dr.rectangle((X(i) - bw / 2, y1, X(i) + bw / 2, max(y2, y1 + 3)), fill=cc)
        if t >= 4 and x.get("price"):
            txt(dr, (W // 2, 930), f"السعر الآن {px(x['price'])}$", 40, WHITE, "black")
        y = 1030
        for bi, (head, lines) in enumerate(body):
            t0 = 4.5 + bi * 2.8
            if t < t0:
                break
            a = ease((t - t0) / 0.6)
            col = tuple(int(c * a + BG[j] * (1 - a)) for j, c in enumerate(GOLD))
            txt(dr, (1000, y), head, 38, col, "black", "ra")
            y += 58
            for ln in lines:
                cw = tuple(int(c * a + BG[j] * (1 - a)) for j, c in enumerate(WHITE))
                txt(dr, (1000, y), ln, 36, cw, "semibold", "ra")
                y += 52
            y += 24
        p.stdin.write(im.tobytes())
    p.stdin.close()
    if p.wait() != 0:
        return False
    wav = out.with_suffix(".wav")
    if music(wav, DUR):
        ok = subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", str(raw), "-i", str(wav), "-c:v", "copy",
                             "-c:a", "aac", "-b:a", "128k", "-shortest", "-movflags", "+faststart", str(out)]).returncode == 0
        wav.unlink(missing_ok=True)
        if ok:
            raw.unlink(missing_ok=True)
            return True
    raw.replace(out)
    return True


def find_drafts(token: str, main_chat: str) -> int | None:
    """The owner's private channel or group the bot was added to (no public @name, not the main channel); else the
    private chat where the owner wrote to the bot."""
    j = api(token, "getUpdates", {"allowed_updates": json.dumps(["channel_post", "message", "my_chat_member"]),
                                  "limit": "100"})
    res = (j or {}).get("result")
    res = res if isinstance(res, list) else []
    seen, dm = [], None
    for u in reversed(res):
        c = ((u.get("channel_post") or u.get("message") or u.get("my_chat_member") or {}).get("chat") or {})
        seen.append(f"{c.get('type')}{'@' if c.get('username') else ''}")
        if c.get("type") == "private" and dm is None:
            dm = int(c["id"])
        if c.get("type") not in ("channel", "group", "supergroup") or c.get("username") \
                or str(c.get("id")) == str(main_chat):
            continue
        print("telegram: drafts chat found:", c.get("type"))
        return int(c["id"])
    print("telegram: drafts chat:", "private chat" if dm else "none", "— updates seen:", ",".join(seen) or "none")
    return dm


# ---------------------------------------------------------------- Telegram
def api(token: str, method: str, params: dict, photo: Path | None = None, field: str = "photo") -> dict | None:
    url = f"https://api.telegram.org/bot{token}/{method}"
    try:
        if photo is None:
            req = urllib.request.Request(url, urllib.parse.urlencode(params).encode())
        else:
            bnd = uuid.uuid4().hex
            parts = []
            for k, v in params.items():
                parts.append(f"--{bnd}\r\nContent-Disposition: form-data; name=\"{k}\"\r\n\r\n{v}\r\n".encode())
            mime = "video/mp4" if field == "video" else "image/png"
            parts.append(f"--{bnd}\r\nContent-Disposition: form-data; name=\"{field}\"; filename=\"{photo.name}\"\r\n"
                         f"Content-Type: {mime}\r\n\r\n".encode() + photo.read_bytes() + b"\r\n")
            parts.append(f"--{bnd}--\r\n".encode())
            req = urllib.request.Request(url, b"".join(parts),
                                         {"Content-Type": f"multipart/form-data; boundary={bnd}"})
        with urllib.request.urlopen(req, timeout=120) as r:
            j = json.loads(r.read().decode())
            return j if j.get("ok") else None
    except Exception as exc:  # noqa: BLE001
        print("telegram:", method, type(exc).__name__)
        return None


def send(token: str, chat: str, text: str, silent: bool = False, photo: Path | None = None) -> int | None:
    p = {"chat_id": chat, "disable_web_page_preview": "true"}
    if silent:
        p["disable_notification"] = "true"
    if photo is not None:
        j = api(token, "sendPhoto", dict(p, caption=text[:1024]), photo)
    else:
        j = api(token, "sendMessage", dict(p, text=text[:4096]))
    return (j or {}).get("result", {}).get("message_id") if j else None


FB_API = "https://graph.facebook.com/v23.0"
# owner 2026-12-25: the Facebook Page is gold only (results, the daily note's gold line, gold moves) — no crypto there
FB_ASSETS = ("XAU",)


_FB_PAGE_TOKEN: dict = {}


def _fb_pages(tok: str, pid: str) -> None:
    """Diagnostic: the Pages this token can manage (names only) and whether FACEBOOK_PAGE_ID is one of them."""
    try:
        rq = urllib.request.Request(f"{FB_API}/me/accounts?fields=name,id&limit=50",
                                    headers={"Authorization": f"Bearer {tok}"})
        with urllib.request.urlopen(rq, timeout=30) as r:
            data = json.loads(r.read().decode()).get("data") or []
        names = [str(x.get("name", "")) for x in data]
        hit = [str(x.get("name", "")) for x in data if str(x.get("id")) == pid]
        print("facebook: Pages this token manages:", " | ".join(names) or "none",
              "— FACEBOOK_PAGE_ID is", f"«{hit[0]}»" if hit else "NOT one of them")
        rq = urllib.request.Request(f"{FB_API}/me/permissions", headers={"Authorization": f"Bearer {tok}"})
        with urllib.request.urlopen(rq, timeout=30) as r:
            perms = json.loads(r.read().decode()).get("data") or []
        print("facebook: granted:", ", ".join(f"{p.get('permission')}={p.get('status')}" for p in perms) or "none",
              "— the secret has", len(tok), "characters, starts with", tok[:3])
    except Exception as exc:  # noqa: BLE001
        print("facebook: page list", type(exc).__name__, getattr(exc, "code", ""))


def _page_token(tok: str, pid: str) -> str:
    """2026-12-25 («(#200) Permissions error»): the secret may hold the owner's USER token rather than the Page's.
    Then the Page token is asked from Graph with it (the token rides in a header, never a URL or a log)."""
    if tok in _FB_PAGE_TOKEN:
        return _FB_PAGE_TOKEN[tok]
    out = tok
    try:
        rq = urllib.request.Request(f"{FB_API}/me?fields=id", headers={"Authorization": f"Bearer {tok}"})
        with urllib.request.urlopen(rq, timeout=30) as r:
            me = json.loads(r.read().decode())
        if str(me.get("id")) != pid:
            rq = urllib.request.Request(f"{FB_API}/{pid}?fields=access_token", headers={"Authorization": f"Bearer {tok}"})
            with urllib.request.urlopen(rq, timeout=30) as r:
                pt = json.loads(r.read().decode()).get("access_token")
            if pt:
                out = pt
                print("facebook: the secret is a user token; using the Page token it gives")
            else:
                print("facebook: the secret is a user token and gives no Page token (is the Page chosen?)")
        _fb_pages(tok, pid)
    except Exception as exc:  # noqa: BLE001
        why = ""
        try:
            e = json.loads(exc.read().decode()).get("error") or {}
            why = f"#{e.get('code')}/{e.get('error_subcode', '')} {str(e.get('message', ''))[:160]}"
        except Exception:  # noqa: BLE001
            pass
        print("facebook: token check", type(exc).__name__, getattr(exc, "code", ""), why)
        _fb_pages(tok, pid)
    _FB_PAGE_TOKEN[tok] = out
    return out


def facebook(text: str, photo: Path | None = None) -> bool:
    """The same post on the AI QUANT Facebook Page (owner 2026-12-24). Needs the ledger repository secrets
    FACEBOOK_PAGE_TOKEN (a never-expiring Page token) and FACEBOOK_PAGE_ID; without them nothing happens. The token
    goes in the request body, never in a URL or a log. A failure never stops the Telegram post."""
    # pasted values may carry spaces, new lines or quotes (2026-12-24: «InvalidURL»)
    tok = os.environ.get("FACEBOOK_PAGE_TOKEN", "").strip().strip('"').strip()
    pid = "".join(ch for ch in os.environ.get("FACEBOOK_PAGE_ID", "") if ch.isdigit())
    if not tok or not pid:
        return False
    tok = _page_token(tok, pid)
    try:
        if photo is None:
            req = urllib.request.Request(f"{FB_API}/{pid}/feed",
                                         urllib.parse.urlencode({"message": text, "access_token": tok}).encode())
        else:
            bnd = uuid.uuid4().hex
            parts = [f"--{bnd}\r\nContent-Disposition: form-data; name=\"{k}\"\r\n\r\n{v}\r\n".encode()
                     for k, v in (("caption", text), ("access_token", tok), ("published", "true"))]
            parts.append(f"--{bnd}\r\nContent-Disposition: form-data; name=\"source\"; filename=\"card.png\"\r\n"
                         "Content-Type: image/png\r\n\r\n".encode() + photo.read_bytes() + b"\r\n")
            parts.append(f"--{bnd}--\r\n".encode())
            req = urllib.request.Request(f"{FB_API}/{pid}/photos", b"".join(parts),
                                         {"Content-Type": f"multipart/form-data; boundary={bnd}"})
        with urllib.request.urlopen(req, timeout=90) as r:
            return bool(json.loads(r.read().decode()).get("id"))
    except Exception as exc:  # noqa: BLE001
        code, msg = getattr(exc, "code", ""), ""
        try:                                     # Graph's own error text (never contains the token)
            e = json.loads(exc.read().decode()).get("error") or {}
            msg = f"#{e.get('code')}/{e.get('error_subcode', '')} {str(e.get('message', ''))[:200]}"
        except Exception:  # noqa: BLE001
            pass
        print("facebook:", type(exc).__name__, code, msg)
        if code == 403:                          # whose token is it? (a name, never the token)
            try:
                rq = urllib.request.Request(f"{FB_API}/me?fields=id,name", headers={"Authorization": f"Bearer {tok}"})
                with urllib.request.urlopen(rq, timeout=30) as r:
                    me = json.loads(r.read().decode())
                print("facebook: the token belongs to", "the Page" if str(me.get("id")) == pid else "a USER, not the Page",
                      f"({me.get('name', '')})")
            except Exception:  # noqa: BLE001
                print("facebook: the token could not be read")
        return False


def weekly(events: list, now: datetime) -> str | None:
    """Friday after 21:00 UTC: the trades CLOSED this week (Monday 00:00 UTC on)."""
    start = (now - timedelta(days=now.weekday())).replace(hour=0, minute=0, second=0, microsecond=0)
    closed = [(s, k, d) for _, s, k, d, _ in events if str(d.get("closed", "")) >= start.isoformat()[:19]]
    if not closed:
        return None
    wins = sum(1 for _, k, _ in closed if k == "WIN")
    nets = [float(d["pnl_pct"]) - fee_pct(d["asset"], float(d["entry"])) for _, _, d in closed]
    return (f"📊 ملخص الأسبوع (من {date_ar(start)})\n\n"
            f"صفقات أُغلقت: {len(closed)} — رابحة {wins} ✅، غير رابحة {len(closed) - wins} ❌\n"
            f"مجموع النتائج بعد الرسوم: {pct(sum(nets))} (كل صفقة بنفس الحجم)\n\n"
            f"كل الصفقات منشورة في القناة، والسجل كاملاً هنا:\n{LINK}\n\n{cta()}\n\n{DISCLAIMER}")


def merge_states(states: list) -> dict:
    """2026-12-27 (owner: the same trade and the same video again): what ANY copy of the state says was posted stays
    posted. A run may start from an older checkout, or two pushes may cross; joining the copies never posts twice."""
    states = [s for s in states if isinstance(s, dict) and s.get("v") == 3]
    if not states:
        return {}
    out = dict(states[0])
    for s in states[1:]:
        for k in ("posted", "notes", "edu", "fb_notes", "videos"):
            a, b = out.get(k), s.get(k)
            a = a if isinstance(a, list) else ([a] if a else [])
            b = b if isinstance(b, list) else ([b] if b else [])
            if a or b:
                out[k] = a + [x for x in b if x not in a]
        for k in ("week", "quiet", "last_post"):                     # dates: the latest one
            out[k] = max(out.get(k) or "", s.get(k) or "") or None
        for k, v in s.items():
            if not out.get(k):
                out[k] = v
    return out


def read_state(root: Path) -> dict:
    """The checkout's state joined with the copies named in TG_STATES (record.sh: main as it is now, and what an earlier
    attempt of this same run already posted)."""
    def one(p: Path) -> dict:
        try:
            return json.loads(p.read_text())
        except Exception:  # noqa: BLE001
            return {}
    own = one(root / STATE)
    if own and own.get("v") != 3:                    # an old layout is converted by main() first
        return own
    return merge_states([own] + [one(Path(p)) for p in os.environ.get("TG_STATES", "").split(":") if p])


def main(argv, now: datetime | None = None, feed=None) -> int:
    root = Path(argv[1]) if len(argv) > 1 else Path(".")
    token, chat = os.environ.get("TELEGRAM_BOT_TOKEN", ""), os.environ.get("TELEGRAM_CHAT_ID", "")
    if not token or not chat:
        print("telegram: no secrets, nothing posted")
        return 0
    now = now or datetime.now(timezone.utc)
    silent = now.hour >= 22 or now.hour < 6
    events = load(root)
    st_path = root / STATE
    st = read_state(root)
    if st.get("v") not in (2, 3):
        st = {"v": 3, "posted": [], "pinned": None, "week": None}
    if st.get("v") == 2:                        # 2 → 3: open trades are no longer posted; results from now on
        st.update(v=3, posted=[k for k in st["posted"] if k.endswith(":CLOSE")], notes=[], quiet=None, last_post=None)
    st.setdefault("notes", []); st.setdefault("quiet", None); st.setdefault("last_post", None)
    posted, notes = set(st["posted"]), list(st["notes"])

    def save() -> None:                              # after every single post: a crash later never forgets what went out
        st["posted"], st["notes"] = sorted(posted), notes[-300:]
        st_path.parent.mkdir(parents=True, exist_ok=True)
        st_path.write_text(json.dumps(st, ensure_ascii=False) + "\n")

    if not st["pinned"]:
        mid = send(token, chat, PINNED)
        if mid is None:
            return 0
        api(token, "pinChatMessage", {"chat_id": chat, "message_id": mid, "disable_notification": "true"})
        st["pinned"] = mid
        posted |= {e[0] for e in events}         # a new channel starts from now
        save()
    # the Facebook Page's first post: what the page is (once, when the Page secrets first work)
    if not st.get("fb_intro") and os.environ.get("FACEBOOK_PAGE_TOKEN"):
        intro = PINNED.replace("📌 ما هذه القناة؟", "📌 ما هذه الصفحة؟").replace(
            "تحليل للمعلومة", f"📲 القناة على تلغرام: {CHANNEL}\n\nتحليل للمعلومة")
        if facebook(intro):
            st["fb_intro"] = now.isoformat()
    sent = 0
    for g in groups(events, posted):
        if sent >= MAX_PER_RUN:
            break
        _, side, kind, d, _ = g[0]
        ds, keys = [e[3] for e in g], {e[0] for e in g}
        shown = [e for e in events if e[0] in posted or e[0] in keys]        # the running count: what is published so far
        text = group_caption(side, kind, ds, tally(shown))
        img = root / f".tg_{side}_{d['id']}.png"
        ok = False
        try:
            ok = card(side, kind, d, bars_of(root, d["asset"]), img, tuple(ds[1:]))
        except Exception as exc:  # noqa: BLE001
            print("telegram: card", type(exc).__name__, exc)
        mid = send(token, chat, text, silent, img if ok else None)
        if mid is not None and d["asset"] in FB_ASSETS:
            gold = [e for e in shown if e[3]["asset"] in FB_ASSETS]
            fb_text = group_caption(side, kind, ds, tally(gold)).replace("السجل الحي", "سجل الذهب الحي").replace(
                "تُنشر هنا", "تُنشر في صفحتنا وقناة تلغرام ai_quant_record")
            facebook(fb_text, img if ok else None)
        if ok:
            img.unlink(missing_ok=True)
        if mid is None:
            break
        posted |= keys
        sent += 1
        st["last_post"] = now.isoformat()
        save()
    # TikTok drafts (owner 2026-12-25, after TikTok removed a trade video): no trade videos any more — one daily
    # EDUCATIONAL video «لماذا يتحرك الذهب اليوم؟» from the morning note: gold's chart and the news, no result, no
    # profit figure, no link — sent to the owner's private chat with the bot, who posts it on TikTok.
    items = feed if feed is not None else fetch_feed()
    if not st.get("drafts"):
        st["drafts"] = find_drafts(token, chat)
    dn = next((n for n in items if n.get("kind") == "daily" and str(n.get("id", "")).endswith(now.strftime("%Y%m%d"))), None)
    done = st.get("edu") if isinstance(st.get("edu"), list) else ([st["edu"]] if st.get("edu") else [])
    alt = EDU_ROTATE[now.timetuple().tm_yday % len(EDU_ROTATE)]
    for a in EDU_ASSETS + (alt,):
        key = f"{dn['id']}:{a}" if dn else ""
        if not (st.get("drafts") and dn and key not in done and (dn.get("assets") or {}).get(a)):
            continue
        if a == "XAU" and dn["id"] in done:          # sent before this change
            continue
        mp4 = root / f".tt_edu_{a}.mp4"
        ok = False
        try:
            ok = edu_video(dn, bars_of(root, a), mp4, now, a)
        except Exception as exc:  # noqa: BLE001
            print("telegram: edu video", a, type(exc).__name__, exc)
        if ok:
            j = api(token, "sendVideo", {"chat_id": str(st["drafts"]), "caption": edu_caption(dn, now, a)[:1024],
                                         "supports_streaming": "true"}, mp4, "video")
            if j:
                done.append(key)
                st["edu"] = done[-40:]
                save()
        mp4.unlink(missing_ok=True)
    # a news video after each high-impact US release (the «post» note): the numbers, what they mean, gold's reaction
    for n in items:
        if n.get("kind") != "post" or not st.get("drafts") or f"news:{n.get('id')}" in done:
            continue
        nums = " · ".join(x for x in (f"الفعلي {n['actual']}" if n.get("actual") else "",
                                      f"المتوقع {n['forecast']}" if n.get("forecast") else "",
                                      f"السابق {n['previous']}" if n.get("previous") else "") if x)
        blocks = [("الأرقام", nums), ("ماذا يعني", n.get("verdict", "")), ("رد فعل الأسواق", n.get("reaction", "")),
                  ("الساعات والأيام القادمة", n.get("impact", ""))]
        mp4 = root / ".tt_news.mp4"
        ok = False
        try:
            ok = edu_video({"assets": {"XAU": {"price": (n.get("gold_move") or {}).get("price_now")}}}, bars_of(root, "XAU"),
                           mp4, now, "XAU", title=f"صدر الآن: {event_ar(n)[:40]}", blocks=[b for b in blocks if b[1]])
        except Exception as exc:  # noqa: BLE001
            print("telegram: news video", type(exc).__name__, exc)
        if ok and api(token, "sendVideo", {"chat_id": str(st["drafts"]), "caption": news_caption(n)[:1024],
                                           "supports_streaming": "true"}, mp4, "video"):
            done.append(f"news:{n.get('id')}")
            st["edu"] = done[-40:]
            save()
        mp4.unlink(missing_ok=True)
    st["edu"] = done[-40:]
    # market posts: daily, before / after US data, sharp moves (each once)
    fbn = list(st.get("fb_notes") or [])
    for n in items:
        nid = str(n.get("id", ""))
        # the Facebook Page gets today's notes even when Telegram already had them (the Page joined later)
        if nid in notes and nid not in fbn and os.environ.get("FACEBOOK_PAGE_TOKEN"):
            today = nid.startswith("daily-") and nid.endswith(now.strftime("%Y%m%d"))
            fresh = n.get("kind") in ("post", "move") and now - _ts(n.get("at") or "2000-01-01") < timedelta(hours=6)
            if today or fresh:
                t = note_text(n, now, fb=True)
                if t and facebook(t):
                    fbn.append(nid)
        if not nid or nid in notes or sent >= MAX_PER_RUN:
            continue
        if n.get("kind") == "pre" and _ts(n["time_utc"]) <= now:
            notes.append(nid); continue           # too late for a preview
        if n.get("kind") == "daily" and not nid.endswith(now.strftime("%Y%m%d")):
            notes.append(nid); continue
        text = note_text(n, now)
        if not text:
            continue
        if send(token, chat, text, silent and n.get("kind") != "pre") is None:
            break
        fb_t = note_text(n, now, fb=True)
        if fb_t and facebook(fb_t):
            fbn.append(nid)
        notes.append(nid)
        sent += 1
        save()
    # a quiet day: one line in the afternoon when no result went out today
    today = now.strftime("%Y-%m-%d")
    last = st.get("last_post") or ""
    if now.hour >= QUIET_HOUR and now.hour < 20 and st.get("quiet") != today and not last.startswith(today):
        t = quiet_text(root)
        if t is None or send(token, chat, t) is not None:
            st["quiet"] = today
    wk = now.strftime("%G-W%V")
    if now.weekday() == 4 and now.hour >= 21 and st.get("week") != wk:
        t = weekly(events, now)
        if t is None or send(token, chat, t) is not None:
            st["week"] = wk
    st["fb_notes"] = fbn[-300:]
    save()
    print("telegram: sent", sent)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
