"""owner 2026-12-22 (cost): notes survive a deploy through the store; Gemini 3 is asked to think little."""
from goldquant.account import MemoryStore
from test_v65_market_ai import NOTE, T0, Resp, snap

from goldquant import market_ai as MAI


def mk(path, store, model="gemini-3.6-flash", codes=None):
    bodies = []
    codes = list(codes or [])

    def post(url, params=None, json=None, timeout=None, headers=None):
        bodies.append((url, json))
        return Resp(NOTE, codes.pop(0) if codes else 200)
    m = MAI.MarketAI(lambda a: snap(), lambda: [], path, key="k", model=model, post=post, clock=lambda: T0, store=store)
    return m, bodies


def test_note_survives_a_wiped_disk(tmp_path):
    store = MemoryStore()
    m, _ = mk(tmp_path / "a", store)
    b = m.refresh("XAU")
    m2, bodies = mk(tmp_path / "fresh_disk", store)               # a new deploy: empty disk, same store
    assert m2.get("XAU")["id"] == b["id"] and m2.due("XAU") is None and bodies == []


def test_low_thinking_for_gemini3_and_retry_without_it(tmp_path):
    m, bodies = mk(tmp_path, None)
    m.refresh("XAU")
    assert bodies[0][1]["generationConfig"]["thinkingConfig"] == {"thinkingLevel": "low"}
    m2, b2 = mk(tmp_path / "b", None, codes=[400, 200])
    assert m2.refresh("XAU") is not None
    assert "thinkingConfig" in b2[0][1]["generationConfig"] and "thinkingConfig" not in b2[1][1]["generationConfig"]
    assert "gemini-3.6-flash" in b2[1][0]                         # same model, not the next one
    m3, b3 = mk(tmp_path / "c", None, model="gemini-2.5-flash")
    m3.refresh("XAU")
    assert "thinkingConfig" not in b3[0][1]["generationConfig"]
