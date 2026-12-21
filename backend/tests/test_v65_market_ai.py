"""2026-12-21: «ماذا يقول السوق؟» — the AI market note (no network: the Gemini call is faked)."""
import json
from datetime import datetime, timedelta, timezone

from goldquant import market_ai as MAI

T0 = datetime(2026, 12, 21, 12, tzinfo=timezone.utc)


def snap(last=3645.0, prev=3644.0):
    h1 = [["t", 0, 0, 0, 3640.0]] * 30 + [["t", 0, 0, 0, prev], ["t", 0, 0, 0, last]]
    return {"price": last, "atr_h1": 6.0, "bars": {"H1": h1, "D1": [["t", 0, 0, 0, 3600.0]] * 10},
            "outlooks": [{"horizon": "HOURS", "trend": "UP", "supports": [3620], "resistances": [3675]}]}


class Resp:
    def __init__(self, note, code=200):
        self.status_code, self.note = code, note

    def json(self):
        return {"candidates": [{"content": {"parts": [{"text": "```json\n" + json.dumps(self.note) + "\n```"}]},
                                "groundingMetadata": {"groundingChunks": [{"web": {"uri": "https://x/1", "title": "reuters.com"}}]}}]}


NOTE = {"state": "QUIET", **{l: {"why_title": "t", "why": "w", "drivers": ["d"], "technical": ["x"], "expect": "e",
                                 "cash": "c", "holder": "h"} for l in MAI.LANGS}}


def mk(tmp_path, s, note=NOTE, key="k", code=200):
    sent = []
    def post(url, params=None, json=None, timeout=None, headers=None):
        sent.append(json["contents"][0]["parts"][0]["text"]); return Resp(note, code)
    m = MAI.MarketAI(lambda a: s, lambda: [], tmp_path, key=key, post=post, clock=lambda: T0)
    return m, sent


def test_regular_note_cached_with_sources(tmp_path):
    m, sent = mk(tmp_path, snap())
    assert m.due("XAU") == "REGULAR"
    b = m.refresh("XAU")
    assert b["text"]["ar"]["why"] == "w" and b["sources"][0]["title"] == "reuters.com"
    assert "3645" in sent[0] and "Google Search" in sent[0]
    assert m.due("XAU") is None                                   # fresh for 4 h
    m2, _ = mk(tmp_path, snap())
    assert m2.get("XAU")["id"] == b["id"]                          # persisted


def test_sharp_move_asks_why(tmp_path):
    m, sent = mk(tmp_path, snap(last=3700.0, prev=3640.0))      # +1.6 % in an hour, usual ≈ 0.16 %/h
    assert m.due("XAU") == "MOVE_UP"
    b = m.refresh("XAU", "MOVE_UP")
    assert b["state"] == "MOVE_UP" and "RISE" in sent[0]


def test_failure_keeps_old_and_no_key_does_nothing(tmp_path):
    m, _ = mk(tmp_path, snap())
    old = m.refresh("XAU")
    bad, _ = mk(tmp_path, snap(), note={"state": "x"})
    assert bad.refresh("XAU") is None and bad.get("XAU")["id"] == old["id"]
    off, sent = mk(tmp_path, snap(), key="")
    assert off.refresh("XAU") is None and not sent and not off.enabled
