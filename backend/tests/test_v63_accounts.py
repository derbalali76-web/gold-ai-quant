"""Accounts (owner 2026-12-20): 30-day trial per account AND per device; subscriptions decide over the trial."""
import sys
from datetime import datetime, timedelta, timezone
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from goldquant import account as A  # noqa: E402

T0 = datetime(2026, 12, 21, tzinfo=timezone.utc)


class Clock:
    def __init__(self): self.t = T0
    def __call__(self): return self.t


def test_trial_runs_30_days_then_expires():
    c = Clock(); acc = A.Accounts(A.MemoryStore(), "s", c)
    s = acc.status("u1", "a@x.com", "dev1")
    assert s.state == "trial" and s.as_dict()["trial_days_left"] == 30
    c.t = T0 + timedelta(days=29, hours=23)
    assert acc.status("u1", "a@x.com", "dev1").state == "trial"
    c.t = T0 + timedelta(days=30, minutes=1)
    assert acc.status("u1", "a@x.com", "dev1").state == "expired"


def test_second_account_on_same_device_gets_no_new_trial():
    c = Clock(); acc = A.Accounts(A.MemoryStore(), "s", c)
    acc.status("u1", "a@x.com", "dev1")
    c.t = T0 + timedelta(days=31)
    s2 = acc.status("u2", "b@x.com", "dev1")       # a fresh e-mail on the same phone
    assert s2.state == "expired"
    assert acc.status("u3", "c@x.com", "dev2").state == "trial"   # another phone: its own trial


def test_purchase_makes_subscribed_and_only_when_active():
    c = Clock(); acc = A.Accounts(A.MemoryStore(), "s", c)
    acc.status("u1", "a@x.com", "dev1")
    later = (T0 + timedelta(days=365)).strftime("%Y-%m-%dT%H:%M:%SZ")
    acc.record_purchase("u1", "bad", check=lambda t: {"active": False, "expiry": None, "plan": None})
    c.t = T0 + timedelta(days=40)
    assert acc.status("u1", "a@x.com", "dev1").state == "expired"
    acc.record_purchase("u1", "tok", check=lambda t: {"active": True, "expiry": later, "plan": "yearly"})
    s = acc.status("u1", "a@x.com", "dev1")
    assert s.state == "subscribed" and s.plan == "yearly"


def test_device_kept_hashed():
    st = A.MemoryStore(); A.Accounts(st, "salt", Clock()).status("u1", "a@x.com", "ANDROID-ID-123")
    keys = [k for (col, k) in st.d if col == "aq_devices"]
    assert keys and "ANDROID-ID-123" not in keys[0] and len(keys[0]) == 40


def test_endpoints_check_the_token(monkeypatch):
    from fastapi.testclient import TestClient
    from goldquant.api import create_app
    c = TestClient(create_app(":memory:"))
    monkeypatch.setattr(A, "verify_id_token", lambda t, p: (_ for _ in ()).throw(ValueError("bad")))
    assert c.post("/account/status", json={"id_token": "x", "android_id": "d"}).status_code == 401
    monkeypatch.setattr(A, "verify_id_token", lambda t, p: {"uid": "u9", "email": "z@x.com"})
    r = c.post("/account/status", json={"id_token": "ok", "android_id": "d"}).json()
    assert r["state"] == "trial" and r["trial_days_left"] == 30 and r["plans"]["yearly"] == 79.99


def test_delete_keeps_device_so_no_new_trial():
    c = Clock(); st = A.MemoryStore(); acc = A.Accounts(st, "s", c)
    acc.status("u1", "a@x.com", "dev1")
    acc.delete("u1")
    assert st.get("aq_users", "u1") is None
    c.t = T0 + timedelta(days=31)
    assert acc.status("u1", "a@x.com", "dev1").state == "expired"   # same phone: still the old trial


def test_referral_week_for_invited_and_for_inviter_when_paid():
    c = Clock(); acc = A.Accounts(A.MemoryStore(), "s", c)
    code = acc.status("inviter", "a@x.com", "devA").ref_code
    assert code.startswith("AQ-") and len(code) == 7
    acc.status("friend", "b@x.com", "devB")
    assert acc.apply_referral("friend", "aq-" + code[3:].lower()) == "ok"
    assert acc.apply_referral("friend", code) == "already"
    assert acc.apply_referral("inviter", code) == "own"
    c.t = T0 + timedelta(days=33)                       # 30 + 7: the friend is still in his trial
    assert acc.status("friend", "b@x.com", "devB").state == "trial"
    assert acc.status("inviter", "a@x.com", "devA").state == "expired"
    later = (T0 + timedelta(days=400)).strftime("%Y-%m-%dT%H:%M:%SZ")
    acc.record_purchase("friend", "t", check=lambda t: {"active": True, "expiry": later, "plan": "yearly"})
    s = acc.status("inviter", "a@x.com", "devA")        # inviter's week starts counting from the trial end
    assert s.ref_paid == 1 and s.ref_signed == 1
    c.t = T0 + timedelta(days=36)
    assert acc.status("inviter", "a@x.com", "devA").state == "trial"
    acc.record_purchase("friend", "t", check=lambda t: {"active": True, "expiry": later, "plan": "yearly"})
    assert acc.status("inviter", "a@x.com", "devA").ref_paid == 1   # rewarded once


def test_referral_refused_on_reused_device():
    c = Clock(); acc = A.Accounts(A.MemoryStore(), "s", c)
    code = acc.status("inviter", "a@x.com", "devA").ref_code
    acc.status("first", "f@x.com", "devB")
    acc.status("second", "s@x.com", "devB")             # a second account on the same phone
    assert acc.apply_referral("second", code) == "not_eligible"


def test_owner_email_free_forever():
    from datetime import datetime, timedelta, timezone
    from goldquant.account import Accounts, MemoryStore
    t = [datetime(2026, 1, 1, tzinfo=timezone.utc)]
    a = Accounts(MemoryStore(), salt="x", clock=lambda: t[0])
    assert a.status("u1", "DerbalAli76@gmail.com", "dev1").state == "subscribed"
    t[0] += timedelta(days=3650)
    s = a.status("u1", "derbalali76@gmail.com", "dev1")
    assert s.state == "subscribed" and s.plan == "lifetime"
    assert a.status("u2", "someone@gmail.com", "dev2").state == "trial"
