"""Public Telegram channel (owner 2026-12-24): the official record's live trades, wins and losses, a pinned
explanation, a weekly summary — nothing chosen afterwards, nothing posted twice."""
import importlib.util
import json
from datetime import datetime, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
spec = importlib.util.spec_from_file_location("telegram_post", ROOT / "ledger" / "telegram_post.py")
T = importlib.util.module_from_spec(spec); spec.loader.exec_module(T)


def _write(root: Path, buys: list, sells: list):
    (root / "studies").mkdir(parents=True, exist_ok=True)
    (root / T.FILES["b"]).write_text("\n".join(json.dumps(x) for x in buys) + "\n")
    (root / T.FILES["s"]).write_text("\n".join(json.dumps(x) for x in sells) + "\n")


def ev(kind, rec, **d):
    return {"kind": kind, "recorded_at": rec, "data": d}


BUYS = [
    ev("OPEN", "2026-12-20T10:00:00Z", asset="XAU", entry=3700.0, id=1, opened="2026-12-20T10:00:00Z"),   # before live
    ev("OPEN", "2026-12-24T08:00:00Z", asset="XAU", entry=3656.48, id=2, opened="2026-12-24T07:53:03Z"),
    ev("WIN", "2026-12-24T09:00:00Z", asset="XAU", entry=3656.48, id=2, opened="2026-12-24T07:53:03Z",
       closed="2026-12-24T09:00:00Z", pnl_pct=0.41),
]
SELLS = [
    ev("OPEN", "2026-12-24T12:00:00Z", asset="BTC", entry=48000.0, id=7, opened="2026-12-24T12:00:00Z"),
    ev("STOP", "2026-12-25T12:00:00Z", asset="BTC", entry=48000.0, id=7, opened="2026-12-24T12:00:00Z",
       closed="2026-12-25T12:00:00Z", pnl_pct=-1.2, why="time"),
]


def test_live_only_and_texts():
    import tempfile
    with tempfile.TemporaryDirectory() as d:
        root = Path(d); _write(root, BUYS, SELLS)
        e = T.load(root)
        assert [k for k, *_ in e] == ["b:2:OPEN", "b:2:CLOSE", "s:7:OPEN", "s:7:CLOSE"]
        o = T.open_text("b", e[0][3])
        assert "3,656.48" in o and "3,671.48" in o and "3,473.66" in o and "ليس نصيحة مالية" in o
        assert T.close_text("b", "WIN", e[1][3]).startswith("✅") and "+0.41%" in T.close_text("b", "WIN", e[1][3])
        s = T.close_text("s", "STOP", e[3][3])
        assert s.startswith("⌛") and "−1.20%" in s and "−1.35%" in s       # loss shown, after the 0.15 % fees
        so = T.open_text("s", e[2][3])
        assert "47,688.00" in so and "50,400.00" in so                        # target −0.65 %, stop +5 %


def test_first_run_pins_then_posts_only_new(monkeypatch):
    import tempfile
    sent, pins = [], []
    monkeypatch.setenv("TELEGRAM_BOT_TOKEN", "t"); monkeypatch.setenv("TELEGRAM_CHAT_ID", "@c")

    def fake_api(token, method, params):
        if method == "sendMessage":
            sent.append(params["text"]); return {"ok": True, "result": {"message_id": len(sent)}}
        pins.append(params["message_id"]); return {"ok": True}
    monkeypatch.setattr(T, "api", fake_api)
    with tempfile.TemporaryDirectory() as d:
        root = Path(d); _write(root, BUYS[:2], [])
        T.main(["x", str(root)], now=datetime(2026, 12, 24, 10, tzinfo=timezone.utc))
        assert pins == [1] and sent[0].startswith("📌") and "1 صفقة" in sent[1] and len(sent) == 2
        _write(root, BUYS, SELLS)
        T.main(["x", str(root)], now=datetime(2026, 12, 25, 13, tzinfo=timezone.utc))
        assert len(sent) == 5 and sent[2].startswith("✅") and sent[3].startswith("🔴") and sent[4].startswith("⌛")
        T.main(["x", str(root)], now=datetime(2026, 12, 25, 14, tzinfo=timezone.utc))
        assert len(sent) == 5                                                 # nothing twice


def test_weekly_summary_friday_once(monkeypatch):
    import tempfile
    sent = []
    monkeypatch.setenv("TELEGRAM_BOT_TOKEN", "t"); monkeypatch.setenv("TELEGRAM_CHAT_ID", "@c")
    monkeypatch.setattr(T, "api", lambda t, m, p: (sent.append(p.get("text", "")) or {"ok": True, "result": {"message_id": 1}}))
    with tempfile.TemporaryDirectory() as d:
        root = Path(d); _write(root, BUYS, SELLS)
        fri = datetime(2026, 12, 25, 21, 30, tzinfo=timezone.utc)
        T.main(["x", str(root)], now=fri)
        T.main(["x", str(root)], now=fri)
        w = [s for s in sent if s.startswith("📊")]
        assert len(w) == 1 and "صفقات أُغلقت: 2" in w[0] and "رابحة 1" in w[0]


def test_no_secrets_does_nothing(monkeypatch, tmp_path):
    monkeypatch.delenv("TELEGRAM_BOT_TOKEN", raising=False)
    assert T.main(["x", str(tmp_path)]) == 0
