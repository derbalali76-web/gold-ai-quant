"""Public Telegram channel (owner 2026-12-24, «اريدها صفحة احترافية»): every live trade of the record the moment it
closes (win or loss, chart card + caption), nothing at the open, market posts from the server's feed — each once."""
import importlib.util
import json
import tempfile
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
    ev("WIN", "2026-12-20T12:00:00Z", asset="XAU", entry=3700.0, exit=3715.0, id=1, opened="2026-12-20T10:00:00Z",
       closed="2026-12-20T12:00:00Z", pnl_pct=0.4),
    ev("OPEN", "2026-12-24T08:00:00Z", asset="XAU", entry=3656.48, id=2, opened="2026-12-24T07:53:03Z"),
    ev("WIN", "2026-12-24T11:00:00Z", asset="XAU", entry=3656.48, exit=3671.48, id=2, opened="2026-12-24T07:53:03Z",
       closed="2026-12-24T11:00:00Z", pnl_pct=0.41),
]
SELLS = [
    ev("OPEN", "2026-12-24T12:00:00Z", asset="BTC", entry=48000.0, id=7, opened="2026-12-24T12:00:00Z"),
    ev("STOP", "2026-12-26T12:00:00Z", asset="BTC", entry=48000.0, exit=48576.0, id=7, opened="2026-12-24T12:00:00Z",
       closed="2026-12-26T12:00:00Z", pnl_pct=-1.2, why="time"),
]


def test_closed_live_only_and_captions():
    with tempfile.TemporaryDirectory() as d:
        root = Path(d); _write(root, BUYS, SELLS)
        e = T.load(root)
        assert [k for k, *_ in e] == ["b:2:CLOSE", "s:7:CLOSE"]                 # no opens, nothing before live
        w = T.caption("b", "WIN", e[0][3], T.tally(e, 1))
        assert w.startswith("✅") and "3,656.48" in w and "3,671.48" in w and "+0.41%" in w and "ليس نصيحة مالية" in w
        assert "1 ✅ و0 ❌" in w and "3 ساعات" in w
        s = T.caption("s", "STOP", e[1][3], T.tally(e, 2))
        assert s.startswith("⌛") and "−1.20%" in s and "−1.35%" in s and "يومين" in s and "1 ✅ و1 ❌" in s


def _fake(sent, photos):
    def api(token, method, params, photo=None):
        if method == "pinChatMessage":
            return {"ok": True}
        if method == "getUpdates":
            return {"ok": True, "result": []}
        sent.append(params.get("text") or params.get("caption") or "")
        if photo is not None:
            photos.append(photo)
        return {"ok": True, "result": {"message_id": len(sent)}}
    return api


def test_first_run_pins_then_results_and_notes_once(monkeypatch):
    sent, photos = [], []
    monkeypatch.setenv("TELEGRAM_BOT_TOKEN", "t"); monkeypatch.setenv("TELEGRAM_CHAT_ID", "@c")
    monkeypatch.setattr(T, "api", _fake(sent, photos))
    with tempfile.TemporaryDirectory() as d:
        root = Path(d); _write(root, BUYS[:3], [])
        T.main(["x", str(root)], now=datetime(2026, 12, 24, 10, tzinfo=timezone.utc), feed=[])
        assert sent[0].startswith("📌") and len(sent) == 1
        _write(root, BUYS, SELLS)
        feed = [{"id": "daily-20261226", "kind": "daily", "mood": "هدوء العطلات", "today": "لا بيانات",
                 "assets": {"XAU": {"line": "ميل للهبوط", "price": 3630.0, "change_24h_pct": -0.4}}},
                {"id": "pre-x", "kind": "pre", "event": "CPI", "time_utc": "2026-12-26T13:30:00Z", "what": "التضخم",
                 "expect": "...", "if_higher": "...", "if_lower": "..."}]
        T.main(["x", str(root)], now=datetime(2026, 12, 26, 13, tzinfo=timezone.utc), feed=feed)
        assert sent[1].startswith("✅") and sent[2].startswith("⌛")
        assert sent[3].startswith("☀️") and "3,630.00" in sent[3] and sent[4].startswith("⏰")
        T.main(["x", str(root)], now=datetime(2026, 12, 26, 13, 30, tzinfo=timezone.utc), feed=feed)
        assert len(sent) == 5                                                 # nothing twice


def test_old_state_keeps_results_drops_opens(monkeypatch):
    sent, photos = [], []
    monkeypatch.setenv("TELEGRAM_BOT_TOKEN", "t"); monkeypatch.setenv("TELEGRAM_CHAT_ID", "@c")
    monkeypatch.setattr(T, "api", _fake(sent, photos))
    with tempfile.TemporaryDirectory() as d:
        root = Path(d); _write(root, BUYS, SELLS)
        (root / T.STATE).write_text(json.dumps({"v": 2, "posted": ["b:2:OPEN", "b:2:CLOSE"], "pinned": 5, "week": None}))
        T.main(["x", str(root)], now=datetime(2026, 12, 26, 12, 30, tzinfo=timezone.utc), feed=[])
        assert len(sent) == 1 and sent[0].startswith("⌛")
        st = json.loads((root / T.STATE).read_text())
        assert st["v"] == 3 and "b:2:OPEN" not in st["posted"]


def test_weekly_summary_friday_once(monkeypatch):
    sent, photos = [], []
    monkeypatch.setenv("TELEGRAM_BOT_TOKEN", "t"); monkeypatch.setenv("TELEGRAM_CHAT_ID", "@c")
    monkeypatch.setattr(T, "api", _fake(sent, photos))
    with tempfile.TemporaryDirectory() as d:
        root = Path(d); _write(root, BUYS[:4], [])
        (root / T.STATE).write_text(json.dumps({"v": 3, "posted": ["b:2:CLOSE"], "pinned": 1, "week": None,
                                                "notes": [], "quiet": "2026-12-25", "last_post": None}))
        fri = datetime(2026, 12, 25, 21, 30, tzinfo=timezone.utc)
        T.main(["x", str(root)], now=fri, feed=[])
        T.main(["x", str(root)], now=fri, feed=[])
        weeks = [s for s in sent if s.startswith("📊")]
        assert len(weeks) == 1 and "رابحة 1" in weeks[0]


def test_card_renders_when_fonts_and_bars_exist(tmp_path):
    import pytest
    pytest.importorskip("PIL"); pytest.importorskip("arabic_reshaper"); pytest.importorskip("bidi")
    if T._fonts_dir() is None:
        pytest.skip("no fonts")
    bars = [[f"2026-12-24T{h:02d}:00:00Z", 3650 + h, 3655 + h, 3645 + h, 3652 + h] for h in range(0, 20)]
    d = {"asset": "XAU", "entry": 3656.48, "exit": 3671.48, "id": 2, "opened": "2026-12-24T07:53:03Z",
         "closed": "2026-12-24T11:00:00Z", "pnl_pct": 0.41}
    assert T.card("b", "WIN", d, bars, tmp_path / "c.png") and (tmp_path / "c.png").stat().st_size > 10000


def test_tiktok_caption_and_drafts_channel(monkeypatch):
    d = {"asset": "XAU", "entry": 3656.48, "exit": 3671.48, "id": 2, "opened": "2026-12-24T07:53:03Z",
         "closed": "2026-12-24T11:00:00Z", "pnl_pct": 0.41}
    c = T.tiktok_caption("b", "WIN", d, 0)
    assert c.startswith("✅") and "#الذهب" in c and "ليس نصيحة مالية" in c
    upd = {"ok": True, "result": [
        {"channel_post": {"chat": {"id": -100111, "type": "channel", "username": "ai_quant_record"}}},
        {"my_chat_member": {"chat": {"id": -100222, "type": "channel"}}}]}
    monkeypatch.setattr(T, "api", lambda *a, **k: upd)
    assert T.find_drafts("t", "@ai_quant_record") == -100222


def test_facebook_only_with_secrets(monkeypatch):
    calls = []
    monkeypatch.delenv("FACEBOOK_PAGE_TOKEN", raising=False)
    assert T.facebook("x") is False
    monkeypatch.setenv("FACEBOOK_PAGE_TOKEN", "tok"); monkeypatch.setenv("FACEBOOK_PAGE_ID", "123")

    class R:
        def __enter__(self): return self
        def __exit__(self, *a): return False
        def read(self): return b'{"id": "1"}'
    monkeypatch.setattr(T, "_page_token", lambda tok, pid: tok)
    monkeypatch.setattr(T.urllib.request, "urlopen", lambda req, timeout=0: (calls.append(req), R())[1])
    assert T.facebook("hello") is True
    assert calls[0].full_url.endswith("/123/feed") and b"tok" in calls[0].data and "tok" not in calls[0].full_url


def test_facebook_gold_only(monkeypatch):
    posts, sent, photos = [], [], []
    monkeypatch.setenv("TELEGRAM_BOT_TOKEN", "t"); monkeypatch.setenv("TELEGRAM_CHAT_ID", "@c")
    monkeypatch.setenv("FACEBOOK_PAGE_TOKEN", "x"); monkeypatch.setenv("FACEBOOK_PAGE_ID", "1")
    monkeypatch.setattr(T, "api", _fake(sent, photos))
    monkeypatch.setattr(T, "facebook", lambda text, photo=None: posts.append(text) or True)
    with tempfile.TemporaryDirectory() as d:
        root = Path(d); _write(root, BUYS, SELLS)
        (root / T.STATE).write_text(json.dumps({"v": 3, "posted": [], "pinned": 1, "week": None, "notes": [],
                                                "quiet": "2026-12-26", "last_post": None, "fb_intro": "x", "drafts": 5}))
        feed = [{"id": "daily-20261226", "kind": "daily", "mood": "m", "today": "",
                 "assets": {"XAU": {"line": "ذهب", "price": 3630.0}, "BTC": {"line": "بيتكوين", "price": 49000.0}}}]
        T.main(["x", str(root)], now=datetime(2026, 12, 26, 13, tzinfo=timezone.utc), feed=feed)
        assert any("الذهب" in p and "سجل الذهب الحي" in p for p in posts)          # the gold trade
        assert not any("BTC (بيع" in p for p in posts)                             # no crypto trade
        daily = [p for p in posts if p.startswith("☀️")][0]
        assert "3,630.00" in daily and "49,000.00" not in daily


def test_edu_caption_no_results_no_link():
    n = {"id": "daily-20261226", "kind": "daily", "mood": "m", "today": "t",
         "assets": {"XAU": {"line": "ميل للهبوط", "price": 3630.0}}}
    c = T.edu_caption(n, datetime(2026, 12, 26, 8, tzinfo=timezone.utc))
    assert "لماذا يتحرك الذهب" in c and "ليس نصيحة مالية" in c and "#الذهب" in c
    assert "%" not in c and "t.me" not in c and "قناة" not in c and "ربح" not in c


def test_event_names_in_arabic():
    assert T.event_ar({"event": "Unemployment Claims"}) == "طلبات إعانة البطالة"
    assert T.event_ar({"event": "CPI m/m", "event_ar": "مؤشر أسعار المستهلكين"}) == "مؤشر أسعار المستهلكين"
    assert T.event_ar({"event": "Some New Thing"}) == "Some New Thing"
    assert "طلبات إعانة البطالة" in T.pre_text({"event": "Unemployment Claims", "time_utc": "2026-12-26T13:30:00Z",
                                                "what": "w", "expect": "e", "if_higher": "h", "if_lower": "l"})


def test_a_run_from_an_old_checkout_posts_nothing_twice(monkeypatch):
    """2026-12-27: a queued run started from the commit before the previous run's push and posted its trades again."""
    sent, photos = [], []
    monkeypatch.setenv("TELEGRAM_BOT_TOKEN", "t"); monkeypatch.setenv("TELEGRAM_CHAT_ID", "@c")
    monkeypatch.setattr(T, "api", _fake(sent, photos))
    now = datetime(2026, 12, 26, 13, tzinfo=timezone.utc)
    feed = [{"id": "daily-20261226", "kind": "daily", "mood": "م", "assets": {"XAU": {"line": "س", "price": 3630.0}}}]
    old = {"v": 3, "posted": [], "pinned": 5, "week": None, "notes": [], "drafts": 9, "edu": ["daily-20261225:XAU"]}
    monkeypatch.setattr(T, "edu_video", lambda *a, **k: True)
    monkeypatch.setattr(T, "bars_of", lambda *a: [])
    videos = []
    fake = _fake(sent, photos)
    def api(token, method, params, photo=None, field="photo"):
        if method == "sendVideo":
            videos.append(params["caption"]); return {"ok": True}
        return fake(token, method, params, photo)
    monkeypatch.setattr(T, "api", api)
    with tempfile.TemporaryDirectory() as d:
        a, b = Path(d) / "a", Path(d) / "b"
        for r in (a, b):
            _write(r, BUYS, SELLS); (r / T.STATE).write_text(json.dumps(old))
        T.main(["x", str(a)], now=now, feed=feed)
        n, v = len(sent), len(videos)
        assert n >= 3 and v == 1
        monkeypatch.setenv("TG_STATES", f"{a / T.STATE}:{d}/missing.json")
        T.main(["x", str(b)], now=now, feed=feed)                       # b still holds the old state
        assert (len(sent), len(videos)) == (n, v)
        s = json.loads((b / T.STATE).read_text())
        assert {"b:2:CLOSE", "s:7:CLOSE"} <= set(s["posted"]) and "daily-20261226:XAU" in s["edu"]


def test_a_crash_after_a_post_does_not_forget_it(monkeypatch):
    sent, photos = [], []
    monkeypatch.setenv("TELEGRAM_BOT_TOKEN", "t"); monkeypatch.setenv("TELEGRAM_CHAT_ID", "@c")
    monkeypatch.setattr(T, "api", _fake(sent, photos))
    with tempfile.TemporaryDirectory() as d:
        root = Path(d); _write(root, BUYS, SELLS)
        (root / T.STATE).write_text(json.dumps({"v": 3, "posted": [], "pinned": 5, "week": None}))
        def boom():
            raise RuntimeError("crash")
        monkeypatch.setattr(T, "fetch_feed", boom)
        try:
            T.main(["x", str(root)], now=datetime(2026, 12, 26, 13, tzinfo=timezone.utc))
        except RuntimeError:
            pass
        assert {"b:2:CLOSE", "s:7:CLOSE"} <= set(json.loads((root / T.STATE).read_text())["posted"])


def _close(i, entry, exitp, closed="2026-12-26T10:00:00Z", kind="WIN", asset="BNB", pnl=0.49, **k):
    return ev(kind, "2026-12-26T10:03:00Z", asset=asset, entry=entry, exit=exitp, id=i, opened="2026-12-26T07:00:00Z",
              closed=closed, pnl_pct=pnl, **k)


def test_same_hour_same_asset_is_one_message_with_every_trade(monkeypatch):
    sent, photos = [], []
    monkeypatch.setenv("TELEGRAM_BOT_TOKEN", "t"); monkeypatch.setenv("TELEGRAM_CHAT_ID", "@c")
    monkeypatch.setattr(T, "api", _fake(sent, photos))
    with tempfile.TemporaryDirectory() as d:
        root = Path(d)
        _write(root, [_close(1, 465.7, 468.72), _close(2, 465.7, 468.72), _close(3, 1550.0, 1560.0, asset="ETH"),
                      _close(4, 470.0, 460.0, kind="STOP", pnl=-2.1, why="time"),
                      _close(5, 464.0, 467.0, closed="2026-12-26T09:00:00Z")], [_close(6, 470.0, 467.0)])
        (root / T.STATE).write_text(json.dumps({"v": 3, "posted": [], "pinned": 5, "week": None}))
        T.main(["x", str(root)], now=datetime(2026, 12, 26, 10, 4, tzinfo=timezone.utc), feed=[])
        assert len(sent) == 5                       # 1+2 together; other asset, outcome, hour and direction apart
        g = next(x for x in sent if "صفقتان ناجحتان" in x)
        assert "رقم 1:" in g and "رقم 2:" in g and g.count("+0.34%") == 2 and "2 ✅" in g
        assert "6 صفقة — 5 ✅ و1 ❌" in sent[-1]
        assert len(json.loads((root / T.STATE).read_text())["posted"]) == 6
        T.main(["x", str(root)], now=datetime(2026, 12, 26, 11, 4, tzinfo=timezone.utc), feed=[])
        assert len(sent) == 5


def test_group_caption_fits_a_photo():
    ds = [_close(500 + i, 49633.21, 50027.13, asset="BTC")["data"] for i in range(5)]
    for k, w in (("WIN", {}), ("STOP", {}), ("STOP", {"why": "time"})):
        assert len(T.group_caption("b", k, [dict(d, **w) for d in ds], (120, 26, 45.55))) <= 1024
