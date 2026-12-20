"""Accounts, the 30-day trial and subscriptions (owner 2026-12-20).

* Sign-in: Google through Firebase Auth. The phone sends its Firebase ID token; the server verifies it with Google
  (signature, audience = the Firebase project, expiry). Only the account id (uid) and e-mail are kept.
* Trial: 30 days from the first sign-in, without a card. It is tied to the ACCOUNT and to the DEVICE (the Android ID the
  phone sends, kept hashed): a new account on a device that already used a trial gets that device's trial, not a new one.
* Subscription: bought through Google Play Billing; the server checks the purchase token with the Google Play Developer
  API and keeps the expiry. The phone never decides on its own whether an account is entitled.
* Play Integrity (optional, GOLDQUANT_INTEGRITY=enforce): a token from the phone is decoded by Google; a modified app or
  a non-genuine device is refused.
* Storage: Firestore (collections aq_users, aq_devices) through its REST API with the service account in
  GOLDQUANT_SA_JSON; without it (local runs, tests) an in-memory store that forgets on restart.
"""
from __future__ import annotations

import hashlib
import json
import os
import threading
import time
from dataclasses import dataclass
from datetime import datetime, timedelta, timezone
from typing import Optional

TRIAL_DAYS = 30
PACKAGE = "com.goldaiquant.app"
PRODUCT = "aiquant_pro"                      # one subscription, three base plans: monthly, quarterly, yearly
PLANS = {"monthly": 9.99, "quarterly": 24.99, "yearly": 79.99}   # USD, shown as Google Play returns them


def _now() -> datetime:
    return datetime.now(timezone.utc)


def _iso(t: datetime) -> str:
    return t.strftime("%Y-%m-%dT%H:%M:%SZ")


def _parse(s: Optional[str]) -> Optional[datetime]:
    if not s:
        return None
    return datetime.fromisoformat(s.replace("Z", "+00:00"))


def device_key(android_id: str, salt: str) -> str:
    """The device is kept only as a salted hash of its Android ID."""
    return hashlib.sha256((salt + "|" + android_id.strip()).encode()).hexdigest()[:40]


# ---------------------------------------------------------------- storage
class MemoryStore:
    def __init__(self):
        self.d: dict = {}
        self.lock = threading.Lock()

    def get(self, col: str, key: str) -> Optional[dict]:
        with self.lock:
            v = self.d.get((col, key))
            return dict(v) if v else None

    def put(self, col: str, key: str, value: dict) -> None:
        with self.lock:
            self.d[(col, key)] = dict(value)

    def delete(self, col: str, key: str) -> None:
        with self.lock:
            self.d.pop((col, key), None)


class FirestoreStore:
    """Firestore REST with a service account (scope datastore). Documents hold string fields only."""

    def __init__(self, sa_info: dict):
        from google.oauth2 import service_account
        self.creds = service_account.Credentials.from_service_account_info(
            sa_info, scopes=["https://www.googleapis.com/auth/datastore"])
        self.base = f"https://firestore.googleapis.com/v1/projects/{sa_info['project_id']}/databases/(default)/documents"

    def _h(self) -> dict:
        from google.auth.transport.requests import Request
        if not self.creds.valid:
            self.creds.refresh(Request())
        return {"Authorization": f"Bearer {self.creds.token}"}

    def get(self, col: str, key: str) -> Optional[dict]:
        import requests
        r = requests.get(f"{self.base}/{col}/{key}", headers=self._h(), timeout=10)
        if r.status_code == 404:
            return None
        r.raise_for_status()
        return {k: v.get("stringValue") for k, v in (r.json().get("fields") or {}).items()}

    def put(self, col: str, key: str, value: dict) -> None:
        import requests
        body = {"fields": {k: {"stringValue": "" if v is None else str(v)} for k, v in value.items()}}
        r = requests.patch(f"{self.base}/{col}/{key}", headers=self._h(), json=body, timeout=10)
        r.raise_for_status()

    def delete(self, col: str, key: str) -> None:
        import requests
        r = requests.delete(f"{self.base}/{col}/{key}", headers=self._h(), timeout=10)
        if r.status_code not in (200, 404):
            r.raise_for_status()


def sa_info() -> Optional[dict]:
    raw = os.environ.get("GOLDQUANT_SA_JSON", "").strip()
    return json.loads(raw) if raw else None


def default_store():
    info = sa_info()
    return FirestoreStore(info) if info else MemoryStore()


# ---------------------------------------------------------------- Google checks
def verify_id_token(token: str, project: str) -> dict:
    """Firebase ID token → {'uid', 'email'}; raises ValueError when it is not valid."""
    from google.auth.transport.requests import Request
    from google.oauth2 import id_token
    claims = id_token.verify_firebase_token(token, Request(), audience=project)
    if not claims or not claims.get("sub"):
        raise ValueError("invalid token")
    if not claims.get("email_verified", False):
        raise ValueError("email not verified")
    return {"uid": claims["sub"], "email": claims.get("email", "")}


def _sa_session(scope: str):
    from google.auth.transport.requests import AuthorizedSession
    from google.oauth2 import service_account
    info = sa_info()
    if not info:
        raise RuntimeError("no service account (GOLDQUANT_SA_JSON)")
    return AuthorizedSession(service_account.Credentials.from_service_account_info(info, scopes=[scope]))


def play_subscription(purchase_token: str) -> dict:
    """Google Play Developer API purchases.subscriptionsv2 → {'active', 'expiry', 'plan'}."""
    s = _sa_session("https://www.googleapis.com/auth/androidpublisher")
    r = s.get(f"https://androidpublisher.googleapis.com/androidpublisher/v3/applications/{PACKAGE}"
              f"/purchases/subscriptionsv2/tokens/{purchase_token}", timeout=15)
    r.raise_for_status()
    d = r.json()
    items = d.get("lineItems") or []
    exp = max((_parse(i.get("expiryTime")) for i in items if i.get("expiryTime")), default=None)
    plan = next((i.get("offerDetails", {}).get("basePlanId") for i in items if i.get("productId") == PRODUCT), None)
    state = d.get("subscriptionState", "")
    active = state in ("SUBSCRIPTION_STATE_ACTIVE", "SUBSCRIPTION_STATE_IN_GRACE_PERIOD",
                       "SUBSCRIPTION_STATE_CANCELED") and exp is not None and exp > _now()
    return {"active": active, "expiry": _iso(exp) if exp else None, "plan": plan, "state": state}


def integrity_ok(token: str, nonce: str) -> tuple[bool, str]:
    """Play Integrity decodeIntegrityToken: the genuine app from Google Play, on a genuine device, for this request."""
    s = _sa_session("https://www.googleapis.com/auth/playintegrity")
    r = s.post(f"https://playintegrity.googleapis.com/v1/{PACKAGE}:decodeIntegrityToken",
               json={"integrity_token": token}, timeout=15)
    r.raise_for_status()
    p = r.json().get("tokenPayloadExternal", {})
    if p.get("requestDetails", {}).get("nonce") != nonce:
        return False, "nonce"
    if p.get("appIntegrity", {}).get("appRecognitionVerdict") != "PLAY_RECOGNIZED":
        return False, "app"
    if "MEETS_DEVICE_INTEGRITY" not in (p.get("deviceIntegrity", {}).get("deviceRecognitionVerdict") or []):
        return False, "device"
    return True, "ok"


# ---------------------------------------------------------------- the rules
@dataclass
class Status:
    state: str                 # "subscribed" | "trial" | "expired"
    trial_ends: Optional[str]
    sub_expires: Optional[str]
    plan: Optional[str]
    now: Optional[datetime] = None

    def as_dict(self) -> dict:
        days = None
        if self.state == "trial" and self.trial_ends:
            days = max(0, -int(-(_parse(self.trial_ends) - (self.now or _now())).total_seconds() // 86400))
        return {"state": self.state, "trial_ends": self.trial_ends, "trial_days_left": days,
                "sub_expires": self.sub_expires, "plan": self.plan, "plans": PLANS, "product": PRODUCT}


class Accounts:
    def __init__(self, store=None, salt: Optional[str] = None, clock=_now):
        self.store = store or default_store()
        self.salt = salt or os.environ.get("GOLDQUANT_DEVICE_SALT", "aq-device")
        self.clock = clock

    def status(self, uid: str, email: str, android_id: str) -> Status:
        now = self.clock()
        u = self.store.get("aq_users", uid) or {}
        dk = device_key(android_id, self.salt) if android_id else ""
        dev = self.store.get("aq_devices", dk) if dk else None
        if not u.get("trial_start"):
            # a device that already gave a trial passes on ITS start: a second account there starts no new trial
            start = (dev or {}).get("trial_start") or _iso(now)
            u = {"email": email, "trial_start": start, "first_device": dk, "created": _iso(now),
                 "sub_expires": u.get("sub_expires", ""), "plan": u.get("plan", ""), "purchase_token": u.get("purchase_token", "")}
            self.store.put("aq_users", uid, u)
        if dk and not dev:
            self.store.put("aq_devices", dk, {"trial_start": u["trial_start"], "first_uid": uid})
        exp = _parse(u.get("sub_expires"))
        if exp and exp > now:
            return Status("subscribed", None, u["sub_expires"], u.get("plan") or None, now)
        ends = _parse(u["trial_start"]) + timedelta(days=TRIAL_DAYS)
        return Status("trial" if ends > now else "expired", _iso(ends), u.get("sub_expires") or None, None, now)

    def delete(self, uid: str) -> None:
        """«حذف حسابي»: the account (e-mail, trial date, subscription) goes; the device fingerprint stays, without e-mail."""
        self.store.delete("aq_users", uid)

    def record_purchase(self, uid: str, purchase_token: str, check=play_subscription) -> dict:
        r = check(purchase_token)
        u = self.store.get("aq_users", uid) or {}
        if r["active"]:
            u.update(sub_expires=r["expiry"], plan=r.get("plan") or "", purchase_token=purchase_token)
            self.store.put("aq_users", uid, u)
        return r


_ATTEMPTS: dict = {}


def rate_ok(key: str, per_min: int = 20) -> bool:
    t = time.time()
    a = [x for x in _ATTEMPTS.get(key, []) if t - x < 60]
    a.append(t)
    _ATTEMPTS[key] = a
    return len(a) <= per_min
