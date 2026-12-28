"""2026-12-28: the Google Play review account signs in with a password; nobody else does."""
import pytest

from goldquant import account as A


def _c(email, provider, verified):
    return {"sub": "u", "email": email, "email_verified": verified, "firebase": {"sign_in_provider": provider}}


def test_only_the_review_account_uses_a_password():
    A.check_claims(_c(A.REVIEW_EMAIL, "password", False))
    A.check_claims(_c("someone@gmail.com", "google.com", True))
    for bad in (_c("derbalali76@gmail.com", "password", False), _c("x@y.com", "password", True),
                _c("aiquant.review@gmail.com", "password", True), _c("x@y.com", "google.com", False), {"sub": "u"}):
        with pytest.raises(ValueError):
            A.check_claims(bad)


def test_it_is_open_on_any_phone():
    acc = A.Accounts(A.MemoryStore())
    assert acc.status("r", A.REVIEW_EMAIL, "p1").state == "subscribed"
    assert acc.status("r", A.REVIEW_EMAIL, "p2").state == "subscribed"
