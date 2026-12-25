"""Telegram channel notes (owner 2026-12-24: «اريدها صفحة احترافية»): the public channel @ai_quant_record gets, besides
the record's trades, short professional market posts written by Gemini with Google Search grounding:

- daily   «السوق اليوم»: every morning, one line per asset + the day's events (one call per day).
- pre     before a high-impact US release (within the next 90 minutes): what it is, what is expected, what a higher or
          lower number usually does to gold, the dollar and crypto (one call per event).
- post    after the release (10 minutes to 3 hours later): the published number found by search, against the forecast,
          gold's real move since the release (the app's own bars) and what it may mean (one call per event).
- move    gold or bitcoin moved sharply: the existing market note «لماذا تحرّك؟» (no extra call).

GET /channel/feed (public) answers the notes due now; each note is written once and kept (memory + Firestore), so the
endpoint can never cost more than the notes themselves. Prices come only from the app's numbers; never «buy now».
"""
from __future__ import annotations

import json
import threading
from datetime import datetime, timedelta, timezone
from typing import Callable, Optional

from . import market_ai as MAI

ASSETS = ("XAU", "BTC", "ETH", "SOL", "XRP", "BNB", "DOGE")
DAILY_FROM_UTC = 6          # 07:00 Algiers; the ledger posts the first run from then
PRE = timedelta(minutes=95)
POST_FROM, POST_TO = timedelta(minutes=10), timedelta(hours=3)
RETRY = timedelta(minutes=20)
STORE_COL = "aq_channel_notes"

RULES = """Rules: Arabic (Modern Standard, simple, professional, like a respected financial news channel). Every news
claim from your search results only; if not found, say so — never invent a number or a cause. No certainty about the
future, no «buy now» / «sell now», no guaranteed profit. Use ONLY the app's numbers for any price. Not financial advice.
Answer with ONLY one JSON object, no markdown."""

DAILY = """You write the morning post «السوق اليوم» of a professional Arabic trading channel for {today} (UTC).
Use Google Search now for the news of the last 24 hours and today's agenda (US data, central banks, holidays and
liquidity, crypto news). The app's own numbers per asset: {facts}
High-impact events in the next 24 hours from the app's calendar: {events}
{rules}
Shape: {{"mood": "one line: the general mood of the markets today and why",
 "assets": {{"XAU": "one short line: direction bias and the reason", "BTC": "...", "ETH": "...", "SOL": "...",
             "XRP": "...", "BNB": "...", "DOGE": "..."}},
 "today": "one or two lines: what to watch today (times in UTC)"}}"""

PRE_P = """A high-impact US release is coming: «{name}» at {time} UTC (in about {mins} minutes). Use Google Search now
for the consensus forecast and the previous value, and for what the market expects.
The app's numbers for gold: {facts}
{rules}
Shape: {{"event_ar": "the release's usual Arabic name (e.g. طلبات إعانة البطالة الأسبوعية)",
 "what": "one line: what this data is, for a beginner", "forecast": "the forecast (or empty)",
 "previous": "the previous value (or empty)", "expect": "one line: what the market expects and why it matters now",
 "if_higher": "one line: a stronger number usually does what to the dollar, gold and crypto",
 "if_lower": "one line: a weaker number usually does what"}}"""

POST_P = """The US release «{name}» came out at {time} UTC. Use Google Search now for the PUBLISHED (actual) number,
the forecast and the previous value, and for the first market reaction.
The app's numbers: gold's move since the release: {move}. Gold facts: {facts}
{rules}
Shape: {{"event_ar": "the release's usual Arabic name (e.g. مؤشر أسعار المستهلكين)",
 "actual": "the published number (empty if not found yet)", "forecast": "...", "previous": "...",
 "verdict": "one line: better / worse / in line with the forecast, in plain words",
 "reaction": "one line: what gold, the dollar and crypto did, using only the move above for gold",
 "impact": "one or two lines: what this may mean in the coming hours and days (no certainty)"}}"""

AR_DAYS = ("الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت", "الأحد")


def _now() -> datetime:
    return datetime.now(timezone.utc)


def _imp(e: dict) -> bool:
    return str(e.get("importance") or "").upper() in ("3", "HIGH", "H")


def _short(f: dict) -> dict:
    return {k: f.get(k) for k in ("asset", "price", "market_closed", "change_24h_pct", "change_7d_pct", "frames")}


class Channel:
    def __init__(self, ai: "MAI.MarketAI", snapshot: Callable[[str], dict], calendar: Callable[[], list],
                 store=None, clock=_now):
        self.ai, self.snapshot, self.calendar, self.store, self.clock = ai, snapshot, calendar, store, clock
        self.notes: dict = {}
        self.tried: dict = {}
        self.lock = threading.Lock()

    # ---- keep
    def _get(self, key: str) -> Optional[dict]:
        if key in self.notes:
            return self.notes[key]
        if self.store is not None:
            try:
                d = self.store.get(STORE_COL, key)
                if d and d.get("json"):
                    self.notes[key] = json.loads(d["json"])
                    return self.notes[key]
            except Exception:  # noqa: BLE001
                pass
        return None

    def _put(self, key: str, note: dict) -> None:
        self.notes[key] = note
        if self.store is not None:
            try:
                self.store.put(STORE_COL, key, {"json": json.dumps(note, ensure_ascii=False)})
            except Exception:  # noqa: BLE001
                pass

    def _facts(self, a: str, events=()) -> dict:
        try:
            return MAI.facts(a, self.snapshot(a), list(events))
        except Exception:  # noqa: BLE001
            return {"asset": a}

    def _write(self, key: str, prompt: str) -> Optional[dict]:
        """One Gemini call for [key], at most once per RETRY after a failure."""
        now = self.clock()
        t = self.tried.get(key)
        if t is not None and now - t < RETRY:
            return None
        self.tried[key] = now
        if not self.ai.enabled or not self.ai._budget():
            return None
        try:
            note, src = self.ai._ask(prompt)
        except Exception:  # noqa: BLE001
            return None
        if not isinstance(note, dict):
            return None
        note["sources"] = src
        return note

    # ---- the notes
    def daily(self, now: datetime, events: list) -> Optional[dict]:
        key = f"daily-{now:%Y%m%d}"
        n = self._get(key)
        if n is not None or now.hour < DAILY_FROM_UTC:
            return n
        facts = {a: _short(self._facts(a)) for a in ASSETS}
        ev = [{"time_utc": e.get("time_utc"), "event": e.get("name")} for e in events
              if _imp(e) and now <= _ts(e.get("time_utc")) <= now + timedelta(hours=24)][:8]
        note = self._write(key, DAILY.format(today=f"{AR_DAYS[now.weekday()]} {now:%Y-%m-%d}", rules=RULES,
                                             facts=json.dumps(facts, ensure_ascii=False),
                                             events=json.dumps(ev, ensure_ascii=False)))
        if not note or not isinstance(note.get("assets"), dict) or not note.get("mood"):
            return None
        out = {"id": key, "kind": "daily", "at": now.isoformat(), "mood": note["mood"], "today": note.get("today", ""),
               "assets": {a: {"line": str(note["assets"].get(a, "")), "price": facts[a].get("price"),
                              "closed": facts[a].get("market_closed"), "change_24h_pct": facts[a].get("change_24h_pct")}
                          for a in ASSETS if note["assets"].get(a)},
               "sources": note.get("sources", [])}
        self._put(key, out)
        return out

    def event(self, e: dict, now: datetime) -> Optional[dict]:
        t = _ts(e.get("time_utc"))
        dt = t - now
        slug = "".join(c for c in str(e.get("name", "")).lower() if c.isalnum())[:30]
        if timedelta(0) < dt <= PRE:
            key, kind = f"pre-{t:%Y%m%d%H%M}-{slug}", "pre"
        elif POST_FROM <= -dt <= POST_TO:
            key, kind = f"post-{t:%Y%m%d%H%M}-{slug}", "post"
        else:
            return None
        n = self._get(key)
        if n is not None:
            return n
        gold = self._facts("XAU")
        if kind == "pre":
            note = self._write(key, PRE_P.format(name=e.get("name"), time=f"{t:%H:%M}", mins=int(dt.total_seconds() // 60),
                                                 facts=json.dumps(_short(gold), ensure_ascii=False), rules=RULES))
            ok = note and note.get("what") and note.get("if_higher")
        else:
            mv = self.move_since(t)
            note = self._write(key, POST_P.format(name=e.get("name"), time=f"{t:%H:%M}", rules=RULES,
                                                  move=json.dumps(mv, ensure_ascii=False),
                                                  facts=json.dumps(_short(gold), ensure_ascii=False)))
            ok = note and note.get("verdict") and note.get("impact")
            if ok:
                note["gold_move"] = mv
        if not ok:
            return None
        out = {"id": key, "kind": kind, "at": now.isoformat(), "event": e.get("name"), "time_utc": t.isoformat(),
               **{k: v for k, v in note.items() if k != "sources"}, "sources": note.get("sources", [])}
        self._put(key, out)
        return out

    def move_since(self, t: datetime) -> dict:
        """Gold from the last closed hour before the release to now (the app's own bars)."""
        try:
            snap = self.snapshot("XAU")
            px = float(snap.get("price"))
            bars = (snap.get("bars") or {}).get("H1") or []
            before = [b for b in bars if _ts(b[0]) + timedelta(hours=1) <= t]
            ref = float(before[-1][4]) if before else None
        except Exception:  # noqa: BLE001
            return {}
        if not ref:
            return {"price_now": px}
        return {"price_before": round(ref, 2), "price_now": round(px, 2), "change_usd": round(px - ref, 2),
                "change_pct": round((px / ref - 1) * 100, 2)}

    def moves(self, now: datetime) -> list:
        out = []
        for a in ("XAU", "BTC"):
            try:
                n = self.ai.get(a, count=False)
            except Exception:  # noqa: BLE001
                n = None
            if not n or n.get("state") not in ("MOVE_UP", "MOVE_DOWN"):
                continue
            if now - _ts(n.get("at")) > timedelta(hours=2):
                continue
            ar = (n.get("text") or {}).get("ar") or {}
            out.append({"id": f"move-{n.get('id')}", "kind": "move", "asset": a, "at": n.get("at"), "state": n["state"],
                        "move_pct": n.get("move_pct"), "price": n.get("price"), "title": ar.get("why_title", ""),
                        "why": ar.get("why", ""), "expect": ar.get("expect", ""), "sources": n.get("sources", [])})
        return out

    def feed(self) -> dict:
        now = self.clock()
        with self.lock:
            try:
                events = self.calendar() or []
            except Exception:  # noqa: BLE001
                events = []
            items = []
            d = self.daily(now, events)
            if d:
                items.append(d)
            for e in events:
                if _imp(e) and "USD" in str(e.get("currency", "USD")).upper():
                    try:
                        n = self.event(e, now)
                    except Exception:  # noqa: BLE001
                        n = None
                    if n:
                        items.append(n)
            items += self.moves(now)
        return {"at": now.isoformat(), "enabled": self.ai.enabled, "items": items}


def _ts(s) -> datetime:
    if isinstance(s, datetime):
        return s if s.tzinfo else s.replace(tzinfo=timezone.utc)
    t = datetime.fromisoformat(str(s).replace("Z", "+00:00"))
    return t if t.tzinfo else t.replace(tzinfo=timezone.utc)
