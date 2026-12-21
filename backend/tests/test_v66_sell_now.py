"""record-1.1 (owner 2026-12-21): «بِع الآن» (SELL_REBUY) is recorded as a sale, like «اشترِ الآن» on the buy side."""
import sys
from datetime import datetime, timezone
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "ledger"))
import oursells as S  # noqa: E402


def _t(s):
    return datetime.fromisoformat(s.replace("Z", "+00:00"))


def _idea(seq, at, sell_at, kind="SELL_REBUY"):
    return {"seq": seq, "at": _t(at), "exp": _t("2026-12-22T11:03:00Z"), "kind": kind, "rule": "VIEW-1.1",
            "sell_at": sell_at, "strength": "STRONG"}


def test_sell_now_opens_and_is_bought_back(tmp_path):
    (tmp_path / "studies").mkdir()
    st = {"seq": 0, "open": [], "used": [], "last_bar": {}, "since": S.SINCE}
    lines, now = [], _t("2026-12-21T14:00:00Z")
    ideas = [_idea(1, "2026-12-21T11:03:00Z", 3644.01)]
    S.step(tmp_path, lines, st, "XAU", ["2026-12-21T12:00:00Z", 3640, 3646, 3632, 3634], ideas, now)
    assert [e["kind"] for e in lines] == ["OPEN"] and lines[0]["data"]["kind"] == "SELL_NOW"
    assert lines[0]["data"]["entry"] == 3644.01 and lines[0]["data"]["opened"] == "2026-12-21T11:03:00Z"
    S.step(tmp_path, lines, st, "XAU", ["2026-12-21T13:00:00Z", 3634, 3636, 3622, 3624], ideas, now)
    S.step(tmp_path, lines, st, "XAU", ["2026-12-21T14:00:00Z", 3624, 3640, 3623, 3638], ideas, now)
    win = [e["data"] for e in lines if e["kind"] == "WIN"]
    assert len(win) == 1 and win[0]["kind"] == "SELL_NOW" and win[0]["exit"] == 3629.01 and win[0]["pnl_pct"] > 0


def test_old_sell_now_idea_is_not_opened_late(tmp_path):
    (tmp_path / "studies").mkdir()
    st = {"seq": 0, "open": [], "used": [], "last_bar": {}, "since": S.SINCE}
    lines = []
    S.step(tmp_path, lines, st, "XAU", ["2026-12-21T14:00:00Z", 3640, 3646, 3632, 3634],
           [_idea(1, "2026-12-21T11:03:00Z", 3644.01)], _t("2026-12-21T15:00:00Z"))
    assert lines == []


def test_one_sell_now_per_price(tmp_path):
    (tmp_path / "studies").mkdir()
    st = {"seq": 0, "open": [], "used": [], "last_bar": {}, "since": S.SINCE}
    lines, now = [], _t("2026-12-21T14:00:00Z")
    S.step(tmp_path, lines, st, "XAU", ["2026-12-21T12:00:00Z", 3644, 3650, 3640, 3645],
           [_idea(1, "2026-12-21T11:03:00Z", 3644.01)], now)
    S.step(tmp_path, lines, st, "XAU", ["2026-12-21T13:00:00Z", 3645, 3650, 3640, 3646],
           [_idea(1, "2026-12-21T11:03:00Z", 3644.01), _idea(2, "2026-12-21T12:03:00Z", 3646.0)], now)
    assert [e["kind"] for e in lines] == ["OPEN"]
