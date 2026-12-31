"""Wakes the phones around a major US release (owner 2026-12-31: «التنبيهات لا تعمل والهاتف مغلق … لم يصدر اي شيء عندما ظهر الخبر»).

A silent topic message («look at your own calendar now») one hour before every USD High release and three minutes after it. The
phone writes the notice. Topics live at Firebase: a restart of the free server, which wipes its list of phones, loses nobody."""
from __future__ import annotations

import json
import logging
import time
from datetime import datetime
from typing import Callable, Optional

log = logging.getLogger("goldquant.push")
TOPIC = "aq-news"
URLS = ("https://nfs.faireconomy.media/ff_calendar_thisweek.json",
        "https://raw.githubusercontent.com/derbalali76-web/ai-quant-ledger/main/studies/calendar_ff.json")
# (stage, first second, last second) relative to the release; the window lets a server that was down catch up
STAGES = (("pre", -3600, -1200), ("post", 185, 1800))
REFRESH_S, RETRY_S = 3600, 300


def _get(url: str) -> str:
    import httpx
    r = httpx.get(url, timeout=15, headers={"User-Agent": "Mozilla/5.0 (AIQuant)"})
    r.raise_for_status()
    return r.text


def parse(body: str) -> list[float]:
    """Release times (epoch seconds) of the USD events marked High."""
    out = set()
    for e in json.loads(body):
        if e.get("country") == "USD" and e.get("impact") == "High":
            try:
                out.add(datetime.fromisoformat(e["date"]).timestamp())
            except (KeyError, ValueError, TypeError):
                continue
    return sorted(out)


class NewsWake:
    def __init__(self, send: Callable[[str, dict], bool], get: Callable[[str], str] = _get):
        self.send, self.get = send, get
        self.times: list[float] = []
        self.next_fetch = 0.0
        self.done: set = set()

    def refresh(self, now: float) -> None:
        if now < self.next_fetch:
            return
        self.next_fetch = now + RETRY_S
        for u in URLS:
            try:
                self.times = parse(self.get(u))
                self.next_fetch = now + REFRESH_S
                return
            except Exception as exc:  # noqa: BLE001 — the next source, then the last good list
                log.warning("news calendar failed (%s)", type(exc).__name__)

    def step(self, now: Optional[float] = None) -> int:
        """Sends what is due; once per release and stage (after a restart maybe twice: silent, the phone keeps its own marks)."""
        now = time.time() if now is None else now
        self.refresh(now)
        sent = 0
        for t in self.times:
            for name, a, b in STAGES:
                if a <= now - t <= b and (t, name) not in self.done:
                    if self.send(f"/topics/{TOPIC}", {"type": "news", "stage": name}):
                        self.done.add((t, name))
                        sent += 1
        return sent
