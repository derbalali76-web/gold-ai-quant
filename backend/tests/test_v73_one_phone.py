"""owner 2026-12-24 («ايميل لهاتف واحد»): one account works on one phone; a move every 30 days; the owner is exempt."""
import sys
from datetime import datetime, timedelta, timezone
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from goldquant import account as A  # noqa: E402

T0 = datetime(2026, 12, 24, tzinfo=timezone.utc)


class Clock:
    def __init__(self): self.t = T0
    def __call__(self): return self.t


def test_second_phone_is_refused_first_keeps_working():
    c = Clock(); acc = A.Accounts(A.MemoryStore(), "s", c)
    assert acc.status("u1", "a@x.com", "phoneA").state == "trial"
    s = acc.status("u1", "a@x.com", "phoneB")
    assert s.state == "other_device" and s.move_after is None
    assert s.as_dict()["state"] == "other_device"
    assert acc.status("u1", "a@x.com", "phoneA").state == "trial"


def test_move_then_old_phone_is_refused_and_no_second_move_for_30_days():
    c = Clock(); acc = A.Accounts(A.MemoryStore(), "s", c)
    acc.status("u1", "a@x.com", "phoneA")
    assert acc.move_phone("u1", "a@x.com", "phoneB") == "ok"
    assert acc.status("u1", "a@x.com", "phoneB").state == "trial"
    old = acc.status("u1", "a@x.com", "phoneA")
    assert old.state == "other_device" and old.move_after is not None
    assert acc.move_phone("u1", "a@x.com", "phoneA") == "wait"
    c.t = T0 + timedelta(days=30, minutes=1)
    assert acc.move_phone("u1", "a@x.com", "phoneA") == "ok"
    assert acc.status("u1", "a@x.com", "phoneA").state == "expired"   # the trial itself is not renewed by a move


def test_move_keeps_the_subscription():
    c = Clock(); acc = A.Accounts(A.MemoryStore(), "s", c)
    acc.status("u1", "a@x.com", "phoneA")
    exp = A._iso(T0 + timedelta(days=60))
    acc.record_purchase("u1", "tok", check=lambda t: {"active": True, "expiry": exp, "plan": "monthly"})
    assert acc.status("u1", "a@x.com", "phoneB").state == "other_device"
    assert acc.move_phone("u1", "a@x.com", "phoneB") == "ok"
    assert acc.status("u1", "a@x.com", "phoneB").state == "subscribed"


def test_empty_device_cannot_use_a_bound_account():
    c = Clock(); acc = A.Accounts(A.MemoryStore(), "s", c)
    acc.status("u1", "a@x.com", "phoneA")
    assert acc.status("u1", "a@x.com", "").state == "other_device"
    assert acc.move_phone("u1", "a@x.com", "") == "no_device"


def test_owner_is_free_on_any_phone():
    c = Clock(); acc = A.Accounts(A.MemoryStore(), "s", c)
    assert acc.status("o", "derbalali76@gmail.com", "p1").state == "subscribed"
    assert acc.status("o", "derbalali76@gmail.com", "p2").state == "subscribed"


def test_play_review_account_is_free_on_any_phone():
    c = Clock(); acc = A.Accounts(A.MemoryStore(), "s", c)
    assert acc.status("r", "aiquant.review@gmail.com", "p1").state == "subscribed"
    assert acc.status("r", "AIQuant.Review@gmail.com", "p2").state == "subscribed"
