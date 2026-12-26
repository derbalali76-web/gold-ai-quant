"""2026-12-26 (owner, mockup «نعم»): free until three months after the launch, never less than 30 days for anyone."""
from datetime import datetime, timedelta, timezone

from fastapi.testclient import TestClient

from goldquant import account as ACC
from goldquant import api

UTC = timezone.utc


def make(day):
    t = [day]
    return ACC.Accounts(ACC.MemoryStore(), "s", clock=lambda: t[0]), t


def test_before_the_launch_nobody_is_locked(monkeypatch):
    monkeypatch.delenv("GOLDQUANT_FREE_UNTIL", raising=False)
    monkeypatch.setattr(ACC, "FREE_UNTIL", "")
    a, t = make(datetime(2026, 12, 24, 12, tzinfo=UTC))
    a.status("u", "u@x.com", "p")
    t[0] += timedelta(days=60)
    d = a.status("u", "u@x.com", "p").as_dict()
    assert d["state"] == "trial" and d["launched"] is False and d["trial_start"] == "2026-12-24T12:00:00Z"


def test_the_date_and_at_least_thirty_days(monkeypatch):
    monkeypatch.setenv("GOLDQUANT_FREE_UNTIL", "2027-04-30")
    a, t = make(datetime(2026, 12, 24, tzinfo=UTC))
    s = a.status("old", "o@x.com", "p1")
    assert s.trial_ends == "2027-04-30T23:59:59Z" and s.as_dict()["launched"] is True
    t[0] = datetime(2027, 4, 20, tzinfo=UTC)
    assert a.status("late", "l@x.com", "p2").trial_ends == "2027-05-20T00:00:00Z"
    code = a.status("old", "o@x.com", "p1").ref_code
    assert a.apply_referral("late", code) == "ok"            # an invitation week still comes on top
    assert a.status("late", "l@x.com", "p2").trial_ends == "2027-05-27T00:00:00Z"
    t[0] = datetime(2027, 5, 1, tzinfo=UTC)
    assert a.status("old", "o@x.com", "p1").state == "expired" and a.status("late", "l@x.com", "p2").state == "trial"


def test_sign_in_screen_phase(monkeypatch):
    now = datetime(2027, 2, 1, tzinfo=UTC)
    monkeypatch.setattr(ACC, "FREE_UNTIL", "")
    for v, want in (("", "before"), ("2027-04-30", "2027-04-30"), ("2027-01-31", ""), ("oops", "before")):
        monkeypatch.setenv("GOLDQUANT_FREE_UNTIL", v)
        assert ACC.free_phase(now) == want
    assert TestClient(api.create_app(":memory:")).get("/app/min-build").json()["free"] == "before"
