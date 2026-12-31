"""2026-12-31 (owner: no notice around the Fed minutes with the phone locked): topic wakes that survive a server restart."""
import json

from goldquant import push as PU
from goldquant.news_wake import NewsWake, parse
from goldquant.push import PushService

CREDS = json.dumps({"project_id": "ai-quant-test"})
CAL = json.dumps([
    {"title": "FOMC Meeting Minutes", "country": "USD", "date": "2026-12-30T14:00:00-05:00", "impact": "High"},
    {"title": "Trade Balance", "country": "USD", "date": "2026-12-30T08:30:00-05:00", "impact": "Low"},
    {"title": "CPI y/y", "country": "GBP", "date": "2026-12-30T02:00:00-05:00", "impact": "High"},
    {"title": "broken", "country": "USD", "date": "soon", "impact": "High"}])
T = 1798657200.0  # 2026-12-30 19:00 UTC


def test_calendar_keeps_usd_high_only():
    assert parse(CAL) == [T]


def test_one_wake_before_and_one_after_the_release():
    out = []
    w = NewsWake(lambda to, d: (out.append((to, d["type"], d["stage"])), True)[1], get=lambda u: CAL)
    assert w.step(T - 3700) == 0
    assert w.step(T - 3590) == 1 and w.step(T - 3570) == 0
    assert w.step(T) == 0 and w.step(T + 190) == 1 and w.step(T + 210) == 0
    assert out == [("/topics/aq-news", "news", "pre"), ("/topics/aq-news", "news", "post")]


def test_failed_calendar_uses_the_copy_and_keeps_the_last_list():
    seen = []

    def get(u):
        seen.append(u)
        if len(seen) != 2:
            raise OSError
        return CAL
    w = NewsWake(lambda to, d: True, get=get)
    w.refresh(T - 9000)
    assert w.times == [T] and len(seen) == 2
    w.refresh(T - 9000 + 3601)
    assert w.times == [T]


def test_topic_message_and_topic_phones_are_not_woken_twice(tmp_path, monkeypatch):
    out = []
    s = PushService(tmp_path, creds_json=CREDS, sender=lambda t, p: (out.append((t, p["message"])), True)[1], wake_only=True)
    s.register("t" * 40, ["BTC"], [], "ar", every=0)
    noon = 1765195200.0
    monkeypatch.setattr(PU.time, "time", lambda: noon + 5)
    r = s.tick(lambda a: None, force=True)
    assert r["sent"] == 0 and r["topics"] == 4
    assert {m["topic"] for _, m in out} == {"aq-w15", "aq-w15g", "aq-w60", "aq-w60g"} and all("token" not in m for _, m in out)
    assert s.tick(lambda a: None, force=True)["topics"] == 0
    monkeypatch.setattr(PU.time, "time", lambda: noon + 905)
    assert s.tick(lambda a: None, force=True)["topics"] == 2
    # a restarted server knows no phone and still reaches them
    s2 = PushService(tmp_path / "new", creds_json=CREDS, sender=lambda t, p: True, wake_only=True)
    assert s2.devices() == [] and s2._wake(noon + 1805)["topics"] == 4


def test_gold_topics_sleep_with_the_gold_market(tmp_path):
    out = []
    s = PushService(tmp_path, creds_json=CREDS, sender=lambda t, p: (out.append(t), True)[1], wake_only=True)
    s._wake(1765195200.0 - 2 * 86400)
    assert out == ["/topics/aq-w15", "/topics/aq-w60"]
