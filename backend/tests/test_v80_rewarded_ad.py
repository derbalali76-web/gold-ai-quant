"""2026-12-25 (owner, mockup «نعم»): the rewarded ad — a reading only after Google's signed call (no network)."""
import base64
from urllib.parse import quote

import pytest
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec

from goldquant import ads
from test_v79_chart_photo import app, read  # noqa: F401

KEY = ec.generate_private_key(ec.SECP256R1())
PEM = KEY.public_key().public_bytes(serialization.Encoding.PEM, serialization.PublicFormat.SubjectPublicKeyInfo).decode()


class Keys:
    status_code = 200

    def json(self):
        return {"keys": [{"keyId": 77, "pem": PEM}]}


@pytest.fixture
def google(monkeypatch):
    calls = []

    def get(url, timeout=None):
        calls.append(url)
        return Keys()
    real = ads.Verifier.__init__
    monkeypatch.setattr(ads.Verifier, "__init__", lambda self: real(self, get=get))
    return calls


def signed(ticket, unit=ads.AD_UNIT, key=KEY, kid="77"):
    q = (f"ad_network=5450213213286189855&ad_unit={unit}&custom_data={quote(ticket)}&reward_amount=1"
         f"&reward_item=chart_reading&timestamp=1798232750971&transaction_id=ab12")
    sig = base64.urlsafe_b64encode(key.sign(q.encode(), ec.ECDSA(hashes.SHA256()))).decode().rstrip("=")
    return f"/ads/ssv?{q}&signature={sig}&key_id={kid}"


def ask(c, path="/chart/ad", tok="t0", phone="p0"):
    return c.post(path, json={"id_token": tok, "android_id": phone}).json()


@pytest.fixture
def c(google, app):  # noqa: F811 — the verifier is faked before the app is made
    return app[0]


def test_two_ads_a_day_each_gives_one_reading(c):
    assert ask(c)["why"] == "NOT_NEEDED"
    for _ in range(3):
        read(c)
    for i in range(2):
        a = ask(c)
        assert a["ok"] and a["ads"] == 2 - i
        assert c.get(signed(a["ticket"])).json() == {"result": "ok"}
        assert c.get(signed(a["ticket"])).json() == {"result": "no_ticket"}       # Google calling twice gives one
        q = ask(c, "/chart/quota")
        assert q["bonus"] == 1 and q["ads"] == 1 - i
        assert read(c).json()["ok"] and read(c).json()["why"] == "LIMIT"
    assert ask(c)["why"] == "ADS_LIMIT"


def test_a_second_account_on_the_phone_gets_no_more_ads(c):
    for _ in range(3):
        read(c)
    late = ask(c)["ticket"]
    for _ in range(2):
        assert c.get(signed(ask(c)["ticket"])).json()["result"] == "ok"
        read(c)
    assert c.get(signed(late)).json()["result"] == "full"
    assert ask(c, tok="t1")["why"] == "ADS_LIMIT"


def test_forged_calls_give_nothing(c):
    for _ in range(3):
        read(c)
    t = ask(c)["ticket"]
    other = ec.generate_private_key(ec.SECP256R1())
    assert c.get(signed(t, key=other)).status_code == 403
    assert c.get(signed(t, kid="78")).status_code == 403
    assert c.get(signed(t).replace("reward_amount=1", "reward_amount=9")).status_code == 403
    assert c.get("/ads/ssv").status_code == 403 and c.get("/ads/ssv?a=1&signature=%21&key_id=77").status_code == 403
    assert c.get(signed(t, unit="1")).json()["result"] == "other_unit"
    assert c.get(signed("u0.nope")).json()["result"] == "no_ticket"
    assert ask(c, "/chart/quota")["bonus"] == 0


def test_subscriber_and_switch(c, monkeypatch):
    from goldquant import account as ACC
    monkeypatch.setenv("GOLDQUANT_ADS", "0")
    assert ask(c, "/chart/quota")["ads"] == 0
    monkeypatch.delenv("GOLDQUANT_ADS")
    assert ask(c, "/chart/quota")["ads"] == 2
    monkeypatch.setattr(ACC, "FREE_EMAILS", {"0@x.com"})
    assert ask(c, "/chart/quota")["ads"] == 0 and ask(c)["why"] == "NOT_NEEDED"


def test_keys_down_is_retried_by_google_and_cached_otherwise():
    t, n = [0.0], []

    def get(url, timeout=None):
        n.append(1)
        if len(n) == 1:
            raise OSError()
        return Keys()
    v = ads.Verifier(get=get, clock=lambda: t[0])
    raw = signed("u.t").split("?", 1)[1]
    with pytest.raises(ads.KeysDown):
        v.check(raw)
    t[0] = 61
    assert v.check(raw)["custom_data"] == "u.t" and v.check(raw) and len(n) == 2
    t[0] += ads.KEYS_TTL + 1
    assert v.check(raw) and len(n) == 3
