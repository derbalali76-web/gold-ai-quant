"""«ماذا يقول السوق؟» (owner 2026-12-21, mockup «نعم»): a professional market note per asset, written by Gemini with
Google Search grounding from the day's real news AND the app's own numbers.

- Every 4 hours per asset, and at once after a move larger than twice the usual hourly range («لماذا نزل / صعد؟»).
- Always opens with WHY the market is where it is now: a sharp move, or a quiet market (holidays, waiting for data …).
- Price numbers come only from the app's facts; news only from the search, with the sources kept and shown.
- If no clear cause is found, the note says so — it never invents one.
- Five languages in one call; the note is cached and served to every user (one call per asset, not per user).
- Without GEMINI_API_KEY nothing runs and the endpoint answers «not available».
"""
from __future__ import annotations

import json
import os
import re
import threading
import time
from datetime import datetime, timedelta, timezone
from pathlib import Path
from typing import Callable, Optional

import requests

NAMES = {"XAU": "Gold (XAU/USD)", "BTC": "Bitcoin (BTC)", "ETH": "Ethereum (ETH)", "SOL": "Solana (SOL)",
         "XRP": "XRP", "BNB": "BNB", "DOGE": "Dogecoin (DOGE)"}
LANGS = ("ar", "en", "fr", "es", "pt")
EVERY = timedelta(hours=4)
MOVE_X = 2.0                 # a move over this × the usual hourly range triggers «لماذا تحرّك؟»
MOVE_GAP = timedelta(hours=1)
MOVE_SAME = timedelta(hours=6)  # the same direction again: at most one new «why» note per 6 hours
MAX_CALLS_PER_HOUR = 24
STORE_COL = "aq_market_notes"


def _body(text: str, model: str, thinking: Optional[str]) -> dict:
    gen: dict = {"temperature": 0.3}
    if thinking and model.startswith("gemini-3"):
        gen["thinkingConfig"] = {"thinkingLevel": thinking}
    return {"contents": [{"role": "user", "parts": [{"text": text}]}], "tools": [{"google_search": {}}],
            "generationConfig": gen}


def _now() -> datetime:
    return datetime.now(timezone.utc)


def _closes(bars: list) -> list:
    return [float(b[4]) for b in bars or [] if len(b) >= 5]


def facts(asset: str, snap: dict, events: list) -> dict:
    """The app's own numbers for the note (the model may not add any other price)."""
    px = snap.get("price")
    h1 = _closes((snap.get("bars") or {}).get("H1"))
    d1 = _closes((snap.get("bars") or {}).get("D1"))
    ch = lambda a, b: round((a / b - 1) * 100, 2) if a and b else None  # noqa: E731
    atr = snap.get("atr_h1")
    f = {"asset": NAMES.get(asset, asset), "price": px, "market_closed": snap.get("market_closed"),
         "change_1h_pct": ch(h1[-1], h1[-2]) if len(h1) > 1 else None,
         "change_24h_pct": ch(h1[-1], h1[-25]) if len(h1) > 25 else None,
         "change_7d_pct": ch(d1[-1], d1[-8]) if len(d1) > 8 else None,
         "usual_day_move_pct": round(atr * 24 ** 0.5 / px * 100, 2) if atr and px else None,
         "frames": {}}
    for o in snap.get("outlooks") or []:
        f["frames"][o.get("horizon")] = {"trend": o.get("trend"), "supports": o.get("supports"),
                                         "resistances": o.get("resistances")}
    f["calendar_next_7d"] = [{"time_utc": e.get("time_utc"), "event": e.get("name"), "importance": e.get("importance")}
                             for e in (events or []) if str(e.get("importance") or "").upper() in ("HIGH", "3", "H")][:8]
    return f


def is_move(f: dict, atr_pct: Optional[float]) -> Optional[str]:
    c = f.get("change_1h_pct")
    if c is None or not atr_pct:
        return None
    hourly = atr_pct / 24 ** 0.5
    if abs(c) >= MOVE_X * hourly:
        return "MOVE_UP" if c > 0 else "MOVE_DOWN"
    return None


PROMPT = """You are a senior market analyst writing a short note for beginner and professional traders about {asset}.
Today is {today} (UTC). Use Google Search NOW for the latest news (last 24-72 hours) that move {asset}: central banks
(Fed, ECB, PBoC, central-bank gold buying or selling), inflation and jobs data, the US dollar and yields, geopolitics,
ETF and institutional flows, holidays and liquidity, crypto-specific news (regulation, ETFs, exchanges, large holders)
when relevant. Explain WHY the price is where it is.

The app's own numbers (use ONLY these for any price, level or percentage; never write another price):
{facts}

Situation to explain first: {situation}

Rules:
- Start with the reason for the current situation (a sharp move, or why the market is quiet). If the news does not give
  a clear reason, say plainly that no clear cause was found (e.g. profit-taking or thin liquidity) — never invent one.
- Every news claim must come from your search results. No predictions presented as certain. Not financial advice.
- Describe zones, not orders: say «buy zone» / «sell zone», never «buy now» / «sell now».
- Short, concrete sentences a beginner understands.

Answer with ONLY one JSON object, no markdown, in this exact shape, with the same content in all five languages
(ar = Arabic, en = English, fr = French, es = Spanish, pt = Brazilian Portuguese):
{{"state": "MOVE_UP|MOVE_DOWN|QUIET|NORMAL",
  "ar": {{"why_title": "...", "why": "...", "drivers": ["...", "..."], "technical": ["...", "..."],
          "expect": "...", "cash": "...", "holder": "..."}},
  "en": {{...same keys...}}, "fr": {{...}}, "es": {{...}}, "pt": {{...}}}}
why_title: one line, e.g. «Why did gold fall?» or «Why is the market quiet today?». drivers: 2-4 news points.
technical: 2-3 points from the app's numbers. expect: what usually follows. cash: for someone holding cash.
holder: for someone holding the asset."""


class MarketAI:
    def __init__(self, snapshot: Callable[[str], dict], calendar: Callable[[], list], data_dir: Path,
                 assets: tuple = ("XAU", "BTC", "ETH", "SOL", "XRP", "BNB", "DOGE"),
                 key: Optional[str] = None, model: Optional[str] = None, post=None, clock=_now, store=None):
        self.snapshot, self.calendar, self.assets, self.clock = snapshot, calendar, assets, clock
        self.key = key if key is not None else os.environ.get("GEMINI_API_KEY", "")
        # the first model that answers is kept; GEMINI_MODEL first if set
        self.models = [m for m in ((model or os.environ.get("GEMINI_MODEL", "")), "gemini-3.5-flash", "gemini-2.5-flash",
                                   "gemini-flash-latest") if m]
        self.model = self.models[0]
        # 2026-12-23 (owner: SOL note never came, no reason shown): why the LAST attempt for each asset failed
        self.errors: dict = {}
        # owner 2026-12-22 (cost): a short note needs little hidden «thinking»; most of the paid output was thinking
        self.thinking = os.environ.get("GEMINI_THINKING", "low").strip().lower() or None
        if self.thinking in ("off", "none", "default"):
            self.thinking = None
        self.last_error: Optional[str] = None
        self.post = post or requests.post
        self.path = Path(data_dir) / "market_ai.json"
        self.lock = threading.Lock()
        self.calls: list = []
        self._busy: dict = {}
        try:
            self.cache = json.loads(self.path.read_text(encoding="utf-8"))
        except Exception:  # noqa: BLE001
            self.cache = {}
        # owner 2026-12-22 (cost): the server's disk is wiped on every deploy, so the notes are also kept in Firestore
        # and read back at start — a deploy no longer pays to rewrite all seven notes.
        self.store = store
        self.mode = os.environ.get("GOLDQUANT_MARKET_AI_MODE", "demand").strip().lower()   # demand | schedule
        self.views: dict = {}
        self._unsaved, self._views_saved_at = 0, time.time()
        try:
            self.views = json.loads((self.path.parent / "market_ai_views.json").read_text(encoding="utf-8"))
        except Exception:  # noqa: BLE001
            if self.store is not None:
                try:
                    d = self.store.get(STORE_COL, "_views")
                    self.views = json.loads(d["json"]) if d and d.get("json") else {}
                except Exception:  # noqa: BLE001
                    self.views = {}
        if self.store is not None:
            for a in self.assets:
                if a in self.cache:
                    continue
                try:
                    d = self.store.get(STORE_COL, a)
                    if d and d.get("json"):
                        self.cache[a] = json.loads(d["json"])
                except Exception:  # noqa: BLE001 — no store answer: the note is written again when due
                    pass

    @property
    def enabled(self) -> bool:
        return bool(self.key)

    def get(self, asset: str, count: bool = True) -> Optional[dict]:
        """The note for [asset]. owner 2026-12-22 (cost): notes are written ON DEMAND — a request finds the note
        old (4 h) or the market moving sharply, and a new one is written in the background while the old one is
        served. Nobody opens it: no call is paid."""
        a = asset.upper()
        if count and a in self.assets:
            self._count(a)
        if self.enabled and a in self.assets and not self._busy.get(a):
            self._busy[a] = True
            def run():
                try:
                    d = "REGULAR" if a not in self.cache else self.due(a)
                    if d:
                        self.refresh(a, None if d == "REGULAR" else d)
                finally:
                    self._busy[a] = False
            threading.Thread(target=run, daemon=True).start()
        return self.cache.get(a)

    # ---- how often the note is opened (owner 2026-12-22: «is it worth it?» — answered by numbers after a month)
    def _count(self, a: str) -> None:
        day = self.clock().strftime("%Y-%m-%d")
        with self.lock:
            d = self.views.setdefault(day, {})
            d[a] = d.get(a, 0) + 1
            for k in sorted(self.views)[:-60]:      # keep 60 days
                self.views.pop(k, None)
            self._unsaved += 1
            due = self._unsaved >= 20 or time.time() - self._views_saved_at > 600
        if due:
            self._save_views()

    def _save_views(self) -> None:
        with self.lock:
            raw = json.dumps(self.views)
            self._unsaved, self._views_saved_at = 0, time.time()
        try:
            (self.path.parent / "market_ai_views.json").write_text(raw, encoding="utf-8")
        except Exception:  # noqa: BLE001
            pass
        if self.store is not None:
            try:
                self.store.put(STORE_COL, "_views", {"json": raw})
            except Exception:  # noqa: BLE001
                pass

    def stats(self) -> dict:
        days = sorted(self.views)
        total = {a: sum(self.views[d].get(a, 0) for d in days) for a in self.assets}
        return {"days": len(days), "since": days[0] if days else None, "total": total,
                "per_day": {d: self.views[d] for d in days[-30:]}, "mode": self.mode}

    def _save(self, asset: Optional[str] = None) -> None:
        try:
            self.path.parent.mkdir(parents=True, exist_ok=True)
            self.path.write_text(json.dumps(self.cache, ensure_ascii=False), encoding="utf-8")
        except Exception:  # noqa: BLE001
            pass
        if asset and self.store is not None and asset in self.cache:
            try:
                self.store.put(STORE_COL, asset, {"json": json.dumps(self.cache[asset], ensure_ascii=False)})
            except Exception:  # noqa: BLE001
                pass

    def _budget(self) -> bool:
        now = time.time()
        self.calls = [t for t in self.calls if now - t < 3600]
        return len(self.calls) < MAX_CALLS_PER_HOUR

    def _ask(self, text: str) -> tuple[Optional[dict], list]:
        data = None
        self.last_error = None
        for m in [self.model] + [x for x in self.models if x != self.model]:
            url = f"https://generativelanguage.googleapis.com/v1beta/models/{m}:generateContent"
            body = _body(text, m, self.thinking)
            self.calls.append(time.time())
            # the key goes in the header (works for both key formats; never in the URL or a log)
            r = self.post(url, headers={"x-goog-api-key": self.key, "Content-Type": "application/json"}, json=body, timeout=120)
            code = getattr(r, "status_code", 200)
            if code == 400 and "thinkingConfig" in body["generationConfig"]:
                # a model that does not take the thinking setting: same model again without it
                body = _body(text, m, None)
                self.calls.append(time.time())
                r = self.post(url, headers={"x-goog-api-key": self.key, "Content-Type": "application/json"}, json=body,
                              timeout=120)
                code = getattr(r, "status_code", 200)
            if code == 200:
                self.model, data = m, r.json()
                break
            try:
                msg = (r.json().get("error") or {}).get("message", "")
            except Exception:  # noqa: BLE001
                msg = ""
            self.last_error = f"{m}: HTTP {code} {msg[:160]}"
            if code not in (404, 400):          # only a missing / refused model tries the next one
                break
        if data is None:
            return None, []
        cand = (data.get("candidates") or [{}])[0]
        raw = "".join(p.get("text", "") for p in (cand.get("content") or {}).get("parts", []))
        m = re.search(r"\{.*\}", raw, re.S)
        try:
            note = json.loads(m.group(0)) if m else None
        except Exception:  # noqa: BLE001
            note = None
        src, seen = [], set()
        for ch in (cand.get("groundingMetadata") or {}).get("groundingChunks", []) or []:
            w = ch.get("web") or {}
            if w.get("uri") and w.get("title") and w["title"] not in seen:
                seen.add(w["title"]); src.append({"title": w["title"], "url": w["uri"]})
        return note, src[:5]

    def refresh(self, asset: str, situation: Optional[str] = None) -> Optional[dict]:
        """One note for one asset; the old note stays if anything fails."""
        if not self.enabled:
            return None
        if not self._budget():
            self.errors[asset] = "hourly limit reached — the note is written later"
            return None
        try:
            snap = self.snapshot(asset)
        except Exception as e:  # noqa: BLE001
            self.errors[asset] = f"no market data: {type(e).__name__}: {str(e)[:100]}"
            return None
        try:
            ev = self.calendar() or []
        except Exception:  # noqa: BLE001
            ev = []      # the note is still written without the calendar
        f = facts(asset, snap, ev)
        kind = situation or is_move(f, f.get("usual_day_move_pct"))
        sit = {"MOVE_UP": "a sharp RISE in the last hour (%s %%) — explain why it rose" % f.get("change_1h_pct"),
               "MOVE_DOWN": "a sharp FALL in the last hour (%s %%) — explain why it fell" % f.get("change_1h_pct")}.get(
            kind or "", "the regular update — explain the current state; if the market is calm, explain why it is quiet")
        try:
            note, src = self._ask(PROMPT.format(asset=f["asset"], today=self.clock().strftime("%Y-%m-%d %H:%M"),
                                                facts=json.dumps(f, ensure_ascii=False), situation=sit))
        except Exception as e:  # noqa: BLE001
            self.last_error = f"request failed: {type(e).__name__}"
            self.errors[asset] = self.last_error
            return None
        if not note or not all(isinstance(note.get(l), dict) and note[l].get("why") for l in LANGS):
            self.last_error = self.last_error or "the answer was not the expected JSON"
            self.errors[asset] = self.last_error
            return None
        self.last_error = None
        self.errors.pop(asset, None)
        out = {"asset": asset, "at": self.clock().isoformat(), "state": kind or note.get("state") or "NORMAL",
               "move_pct": f.get("change_1h_pct") if kind else None, "price": f.get("price"),
               "id": f"{asset}-{self.clock().strftime('%Y%m%d%H%M')}", "sources": src,
               "text": {l: note[l] for l in LANGS}}
        with self.lock:
            self.cache[asset] = out
            self._save(asset)
        return out

    def due(self, asset: str) -> Optional[str]:
        """'REGULAR', a move kind, or None."""
        c = self.cache.get(asset)
        now = self.clock()
        at = datetime.fromisoformat(c["at"]) if c else None
        try:
            f = facts(asset, self.snapshot(asset), [])
        except Exception:  # noqa: BLE001
            return None
        mv = is_move(f, f.get("usual_day_move_pct"))
        # owner 2026-12-22 («لا تتكرر»): the same move is not rewritten every hour while it lasts — a new «why» note
        # only for a move in the other direction, or the same one after MOVE_SAME hours
        same = c is not None and c.get("state") == mv
        if mv and (at is None or (now - at >= MOVE_GAP and (not same or now - at >= MOVE_SAME))):
            return mv
        if at is None or now - at >= EVERY:
            return "REGULAR"
        return None

    def loop(self, period: int = 600) -> None:
        while True:
            for a in self.assets:
                try:
                    d = self.due(a)
                    if d:
                        self.refresh(a, None if d == "REGULAR" else d)
                except Exception:  # noqa: BLE001
                    pass
            time.sleep(period)

    def start(self) -> None:
        # «demand» (default): no timer — notes are written when someone opens them (see get)
        if self.mode == "schedule" and self.enabled and os.environ.get("GOLDQUANT_MARKET_AI", "on") != "off":
            threading.Thread(target=self.loop, daemon=True).start()
