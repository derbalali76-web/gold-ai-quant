"""owner 2026-12-22: market notes are written on demand (nobody opens it: nothing is paid) and views are counted."""
import time
from datetime import timedelta

from goldquant import market_ai as MAI
from goldquant.account import MemoryStore
from test_v65_market_ai import NOTE, T0, Resp, snap


def mk(path, clock, store=None):
    calls = []

    def post(url, params=None, json=None, timeout=None, headers=None):
        calls.append(url)
        return Resp(NOTE)
    m = MAI.MarketAI(lambda a: snap(), lambda: [], path, key="k", post=post, clock=lambda: clock[0], store=store)
    return m, calls


def settle(m, a="XAU"):
    for _ in range(100):
        if not m._busy.get(a):
            return
        time.sleep(0.02)


def test_written_only_when_opened_and_only_when_old(tmp_path, monkeypatch):
    monkeypatch.delenv("GOLDQUANT_MARKET_AI_MODE", raising=False)
    clock = [T0]
    m, calls = mk(tmp_path, clock)
    m.start()                                             # demand mode: no timer thread, nothing paid
    assert calls == []
    m.get("XAU"); settle(m)                               # first open: written in the background
    assert len(calls) == 1 and m.get("XAU") is not None; settle(m)
    assert len(calls) == 1                                # fresh: no new call
    clock[0] = T0 + timedelta(hours=5)
    old = m.get("XAU"); settle(m)                         # old note served, a new one written
    assert old is not None and len(calls) == 2


def test_views_are_counted_and_kept(tmp_path):
    store = MemoryStore()
    clock = [T0]
    m, _ = mk(tmp_path / "a", clock, store)
    for _ in range(3):
        m.get("XAU"); settle(m)
    m.get("BTC"); settle(m, "BTC")
    m._save_views()
    st = m.stats()
    assert st["total"]["XAU"] == 3 and st["total"]["BTC"] == 1 and st["mode"] == "demand"
    m2, _ = mk(tmp_path / "fresh_disk", clock, store)     # survives a deploy through the store
    assert m2.stats()["total"]["XAU"] == 3


def test_same_move_not_rewritten_every_hour(tmp_path):
    from test_v65_market_ai import snap as snap0
    clock = [T0]
    calls = []

    def post(url, params=None, json=None, timeout=None, headers=None):
        calls.append(url)
        return Resp(NOTE)
    m = MAI.MarketAI(lambda a: snap0(last=3700.0, prev=3640.0), lambda: [], tmp_path, key="k", post=post,
                     clock=lambda: clock[0])
    assert m.due("XAU") == "MOVE_UP"
    m.refresh("XAU", "MOVE_UP")
    clock[0] = T0 + timedelta(hours=2)
    assert m.due("XAU") is None                           # same rise, 2 h later: no new «why»
    clock[0] = T0 + timedelta(hours=7)
    assert m.due("XAU") == "MOVE_UP"                      # after 6 h it may be written again


def test_v70_error_is_per_asset_and_explained(tmp_path):
    from goldquant import market_ai as MAI
    def snap(a):
        if a == "SOL":
            raise RuntimeError("feed down")
        return {"price": 1.0}
    m = MAI.MarketAI(snap, lambda: [], str(tmp_path), key="k", post=lambda *a, **k: None)
    assert m.refresh("SOL") is None
    assert "no market data" in m.errors["SOL"] and "feed down" in m.errors["SOL"]
    assert "XAU" not in m.errors
