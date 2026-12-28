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
# owner 2026-12-26 (mockup «نعم»): everything free for the first three months after the public launch, and never less than
# TRIAL_DAYS for anyone. "" = not launched yet: free, and the end moves ahead day by day. On launch day write the last free
# day here ("2027-04-30"); GOLDQUANT_FREE_UNTIL on the server wins over it. The date may only ever move later.
FREE_UNTIL = ""
LAUNCH_FREE_DAYS = 90


def free_until() -> str:
    """The last free day (UTC), or "" before the launch."""
    v = os.environ.get("GOLDQUANT_FREE_UNTIL", "").strip() or FREE_UNTIL
    try:
        return datetime.strptime(v, "%Y-%m-%d").strftime("%Y-%m-%d") if v else ""
    except ValueError:
        return FREE_UNTIL


def free_phase(now: datetime) -> str:
    """What the app says before sign-in: "before" the launch, the last free day, or "" once it is over."""
    v = free_until()
    return "before" if not v else v if now < _free_end(v) else ""


def _free_end(day: str) -> datetime:
    return datetime.strptime(day, "%Y-%m-%d").replace(tzinfo=timezone.utc) + timedelta(days=1, seconds=-1)


def base_end(trial_start: datetime, now: datetime) -> datetime:
    """The end of the free use before any invitation week."""
    v = free_until()
    return max(trial_start + timedelta(days=TRIAL_DAYS), _free_end(v) if v else now + timedelta(days=LAUNCH_FREE_DAYS))
MOVE_DAYS = 30                                # owner 2026-12-24 («ايميل لهاتف واحد»): one phone per account, a move every 30 days
REF_DAYS = 7                                  # owner 2026-12-20: a week for the invited (on sign-up) and for the inviter (when the invited pays)
PACKAGE = "com.goldaiquant.app"
PRODUCT = "aiquant_pro"                      # one subscription, base plans: weekly (2026-12-25), monthly, quarterly, yearly
PLANS = {"weekly": 3.99, "monthly": 9.99, "quarterly": 24.99, "yearly": 79.99}   # USD, shown as Google Play returns them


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
_CERT_REQ = None


def verify_id_claims(token: str, project: str) -> dict:
    """Firebase ID token → its verified claims; raises ValueError when it is not valid."""
    global _CERT_REQ
    from google.auth.transport.requests import Request
    from google.oauth2 import id_token
    if _CERT_REQ is None:  # one HTTP session for Google's public certificates
        import requests
        _CERT_REQ = Request(requests.Session())
    claims = id_token.verify_firebase_token(token, _CERT_REQ, audience=project)
    if not claims or not claims.get("sub"):
        raise ValueError("invalid token")
    check_claims(claims)
    return claims


# 2026-12-28 (owner «نعم»): Google's reviewers cannot pass the phone confirmation of a real Google account, so ONE account
# signs in with a password (created by the owner in Firebase; the password is nowhere in this code). Every other
# password account is refused, whatever its e-mail says: no extra trials, nobody else's e-mail.
REVIEW_EMAIL = "aiquant.review+play@gmail.com"


def check_claims(claims: dict) -> None:
    if (claims.get("firebase") or {}).get("sign_in_provider") == "password":
        if (claims.get("email") or "").strip().lower() != REVIEW_EMAIL:
            raise ValueError("password sign-in is for the review account only")
        return
    if not claims.get("email_verified", False):
        raise ValueError("email not verified")


def verify_id_token(token: str, project: str) -> dict:
    """Firebase ID token → {'uid', 'email'}; raises ValueError when it is not valid."""
    claims = verify_id_claims(token, project)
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
    if not token:
        return False, "no_token"
    r = s.post(f"https://playintegrity.googleapis.com/v1/{PACKAGE}:decodeIntegrityToken",
               json={"integrity_token": token}, timeout=15)
    if r.status_code == 400:          # Google says the token itself is not valid
        return False, "bad_token"
    r.raise_for_status()              # our side (API off, quota, outage): the caller decides
    p = r.json().get("tokenPayloadExternal", {})
    rd = p.get("requestDetails", {})
    if rd.get("nonce") != nonce:
        return False, "nonce"
    try:   # 2026-12-24: a token older than 10 minutes is a replay
        if abs(time.time() * 1000 - int(rd.get("timestampMillis", 0))) > 10 * 60_000:
            return False, "old"
    except (TypeError, ValueError):
        return False, "old"
    if p.get("appIntegrity", {}).get("appRecognitionVerdict") != "PLAY_RECOGNIZED":
        return False, "app"
    if "MEETS_DEVICE_INTEGRITY" not in (p.get("deviceIntegrity", {}).get("deviceRecognitionVerdict") or []):
        return False, "device"
    return True, "ok"


# owner's own account(s), free for good; more can be added with GOLDQUANT_FREE_EMAILS (comma-separated) on the server.
# 2026-12-24: + the Google Play review account (reviewers may not use a free trial or buy, and may use several devices)
FREE_EMAILS = {e.strip().lower() for e in ("derbalali76@gmail.com,aiquant.review@gmail.com," + REVIEW_EMAIL + "," +
                                           os.environ.get("GOLDQUANT_FREE_EMAILS", "")).split(",") if e.strip()}


# ---------------------------------------------------------------- the rules
@dataclass
class Status:
    state: str                 # "subscribed" | "trial" | "expired"
    trial_ends: Optional[str]
    sub_expires: Optional[str]
    plan: Optional[str]
    now: Optional[datetime] = None
    ref_code: Optional[str] = None
    ref_signed: int = 0
    ref_paid: int = 0
    referred: bool = False
    trial_start: Optional[str] = None
    move_after: Optional[str] = None   # state "other_device": when this phone may take the account (None = now)

    def as_dict(self) -> dict:
        days = None
        if self.state == "trial" and self.trial_ends:
            days = max(0, -int(-(_parse(self.trial_ends) - (self.now or _now())).total_seconds() // 86400))
        return {"state": self.state, "trial_ends": self.trial_ends, "trial_days_left": days,
                "sub_expires": self.sub_expires, "plan": self.plan, "plans": PLANS, "product": PRODUCT,
                "ref_code": self.ref_code, "ref_signed": self.ref_signed, "ref_paid": self.ref_paid, "referred": self.referred,
                "move_after": self.move_after, "trial_start": self.trial_start,
                "launched": bool(free_until())}


class Accounts:
    def __init__(self, store=None, salt: Optional[str] = None, clock=_now):
        self.store = store or default_store()
        self.salt = salt or os.environ.get("GOLDQUANT_DEVICE_SALT", "aq-device")
        self.clock = clock

    def ref_code(self, uid: str) -> str:
        """The account's own invitation code: AQ- + 4 letters from its id (no 0/O/1/I/L), kept in aq_refcodes."""
        abc = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
        h = int(hashlib.sha256((self.salt + "|ref|" + uid).encode()).hexdigest(), 16)
        for k in range(8):
            code = "AQ-" + "".join(abc[(h >> (5 * (i + 4 * k))) % len(abc)] for i in range(4))
            owner = (self.store.get("aq_refcodes", code) or {}).get("uid")
            if owner in (None, uid):
                if owner is None:
                    self.store.put("aq_refcodes", code, {"uid": uid})
                return code
        return "AQ-" + uid[:6].upper()

    def _bonus(self, u: dict) -> int:
        try:
            return int(u.get("bonus_days") or 0)
        except ValueError:
            return 0

    def status(self, uid: str, email: str, android_id: str) -> Status:
        now = self.clock()
        u = self.store.get("aq_users", uid) or {}
        # owner 2026-12-21 («ايمايلي انا يكون مجانيا للابد»): these verified emails are entitled for good (no trial, no payment)
        if email and email.strip().lower() in FREE_EMAILS:
            if not u.get("ref_code"):
                u = dict(u, email=email, ref_code=self.ref_code(uid), created=u.get("created") or _iso(now))
                self.store.put("aq_users", uid, u)
            return Status("subscribed", None, None, "lifetime", now, ref_code=u["ref_code"],
                          ref_signed=int(u.get("ref_signed") or 0), ref_paid=int(u.get("ref_paid") or 0))
        dk = device_key(android_id, self.salt) if android_id else ""
        dev = self.store.get("aq_devices", dk) if dk else None
        if not u.get("trial_start"):
            # a device that already gave a trial passes on ITS start: a second account there starts no new trial
            start = (dev or {}).get("trial_start") or _iso(now)
            u = dict(u, email=email, trial_start=start, first_device=dk, created=_iso(now),
                     new_device="1" if not dev else "0")
            self.store.put("aq_users", uid, u)
        if dk and not dev:
            self.store.put("aq_devices", dk, {"trial_start": u["trial_start"], "first_uid": uid})
        if not u.get("ref_code"):
            u["ref_code"] = self.ref_code(uid)
            self.store.put("aq_users", uid, u)
        # owner 2026-12-24 («ايميل لهاتف واحد»): the account works on ONE phone. The first phone that signs in holds it;
        # another phone sees «other_device» and may take it over (move) once every MOVE_DAYS days.
        if not u.get("phone"):
            if dk:
                u["phone"] = dk
                self.store.put("aq_users", uid, u)
        elif u.get("phone") != dk:
            return Status("other_device", None, None, None, now, ref_code=u["ref_code"], move_after=self._move_after(u, now))
        bonus = timedelta(days=self._bonus(u))
        ref = dict(ref_code=u["ref_code"], ref_signed=int(u.get("ref_signed") or 0), ref_paid=int(u.get("ref_paid") or 0),
                   referred=bool(u.get("referred_by")), trial_start=u.get("trial_start"))
        exp = _parse(u.get("sub_expires"))
        if exp and exp > now:
            return Status("subscribed", None, u["sub_expires"], u.get("plan") or None, now, **ref)
        # the free launch months, at least 30 days, and every referral week; a subscriber's weeks come after the paid period
        ends = max(base_end(_parse(u["trial_start"]), now), exp or datetime.min.replace(tzinfo=timezone.utc)) + bonus
        return Status("trial" if ends > now else "expired", _iso(ends), u.get("sub_expires") or None, None, now, **ref)

    @staticmethod
    def _move_after(u: dict, now: datetime) -> Optional[str]:
        last = _parse(u.get("phone_moved"))
        if last and last + timedelta(days=MOVE_DAYS) > now:
            return _iso(last + timedelta(days=MOVE_DAYS))
        return None

    def move_phone(self, uid: str, email: str, android_id: str) -> str:
        """This phone takes the account: «ok», «wait» (moved less than MOVE_DAYS days ago) or «no_device»."""
        if not android_id.strip():
            return "no_device"
        u = self.store.get("aq_users", uid) or {}
        dk = device_key(android_id, self.salt)
        if not u or u.get("phone") in (None, "", dk):
            return "ok"
        now = self.clock()
        if self._move_after(u, now):
            return "wait"
        u.update(phone=dk, phone_moved=_iso(now))
        self.store.put("aq_users", uid, u)
        return "ok"

    def mark_genuine(self, uid: str) -> None:
        """2026-12-24: the last time this account came from a genuine Play app (Play Integrity), for gated endpoints."""
        u = self.store.get("aq_users", uid) or {}
        if u:
            u["genuine_at"] = _iso(self.clock())
            self.store.put("aq_users", uid, u)

    def genuine_recently(self, uid: str, hours: int = 24) -> bool:
        t = _parse((self.store.get("aq_users", uid) or {}).get("genuine_at"))
        return bool(t and self.clock() - t <= timedelta(hours=hours))

    def apply_referral(self, uid: str, code: str) -> str:
        """The invited enters a friend's code once: «ok» adds a week to the trial. Refused: no such code, own code,
        already used, an account that is not the first on its phone (a re-used device), or a trial already over."""
        u = self.store.get("aq_users", uid) or {}
        if not u.get("trial_start"):
            return "sign_in_first"
        if u.get("referred_by"):
            return "already"
        owner = (self.store.get("aq_refcodes", code.strip().upper()) or {}).get("uid")
        if not owner:
            return "unknown"
        if owner == uid:
            return "own"
        if u.get("new_device") != "1" or u.get("sub_expires"):
            return "not_eligible"
        if base_end(_parse(u["trial_start"]), self.clock()) <= self.clock():
            return "not_eligible"
        u.update(referred_by=owner, bonus_days=str(self._bonus(u) + REF_DAYS))
        self.store.put("aq_users", uid, u)
        o = self.store.get("aq_users", owner) or {}
        o["ref_signed"] = str(int(o.get("ref_signed") or 0) + 1)
        self.store.put("aq_users", owner, o)
        return "ok"

    def delete(self, uid: str) -> None:
        """«حذف حسابي»: the account (e-mail, trial date, subscription) goes; the device fingerprint stays, without e-mail."""
        self.store.delete("aq_users", uid)

    def record_purchase(self, uid: str, purchase_token: str, check=play_subscription) -> dict:
        r = check(purchase_token)
        u = self.store.get("aq_users", uid) or {}
        if r["active"]:
            u.update(sub_expires=r["expiry"], plan=r.get("plan") or "", purchase_token=purchase_token)
            owner = u.get("referred_by")
            if owner and u.get("ref_rewarded") != "1":          # the inviter's week, once, when the invited pays
                o = self.store.get("aq_users", owner) or {}
                if o:
                    o.update(bonus_days=str(self._bonus(o) + REF_DAYS), ref_paid=str(int(o.get("ref_paid") or 0) + 1))
                    self.store.put("aq_users", owner, o)
                u["ref_rewarded"] = "1"
            self.store.put("aq_users", uid, u)
        return r


_ATTEMPTS: dict = {}


def rate_ok(key: str, per_min: int = 20) -> bool:
    t = time.time()
    a = [x for x in _ATTEMPTS.get(key, []) if t - x < 60]
    a.append(t)
    _ATTEMPTS[key] = a
    return len(a) <= per_min
