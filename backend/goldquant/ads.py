"""The rewarded ad (owner 2026-12-25, mockup «نعم»): who used up the day's chart readings chooses to invite a friend or
to watch an ad — 1 reading per ad, 2 ads a day at most, never for subscribers.

The phone's word is not enough: Google itself calls /ads/ssv after a finished ad, signed (ECDSA) over the raw query
string. The reading is given only then, once per ticket. The ticket was handed out by /chart/ad and is the only thing
about the user that travels through AdMob besides the account id in front of it.
"""
from __future__ import annotations

import base64
import json
import os
import secrets
import threading
import time
from urllib.parse import parse_qs

import requests
from cryptography.exceptions import InvalidSignature
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec

AD_UNIT = "7919108067"            # ca-app-pub-2543802268630336/7919108067
ADS_PER_DAY = 2
AD_READINGS = 1
AD_DAYS = 1                       # the reading won lasts until the end of tomorrow (UTC)
TICKETS = 4                       # the last ones handed out stay valid: Google's call may come late
KEYS_URL = "https://www.gstatic.com/admob/reward/verifier-keys.json"
KEYS_TTL = 12 * 3600              # Google rotates them; never kept over 24 h
KEYS_RETRY = 60                   # an unknown key id asks Google again at most once a minute


class KeysDown(Exception):
    """Google's public keys could not be read: answer 503, Google calls again."""


def enabled() -> bool:
    return os.environ.get("GOLDQUANT_ADS", "1") != "0"


class Verifier:
    def __init__(self, get=requests.get, clock=time.time):
        self.get, self.clock, self.lock = get, clock, threading.Lock()
        self.keys: dict = {}
        self.at = self.tried = -1e12

    def _key(self, kid: str):
        with self.lock:
            now = self.clock()
            stale = now - self.at > KEYS_TTL
            if (stale or kid not in self.keys) and now - self.tried > KEYS_RETRY:
                self.tried = now
                try:
                    r = self.get(KEYS_URL, timeout=10)
                    if r.status_code == 200:
                        self.keys = {str(k["keyId"]): serialization.load_pem_public_key(k["pem"].encode())
                                     for k in r.json()["keys"]}
                        self.at = now
                        stale = False
                except Exception:  # noqa: BLE001 — said below as KeysDown
                    pass
            if stale:
                raise KeysDown()
            return self.keys.get(kid)

    def check(self, raw: str) -> dict | None:
        """The callback's fields when Google signed them, else None."""
        head, mark, tail = raw.partition("&signature=")
        if not mark or len(raw) > 4000:
            return None
        t = parse_qs("signature=" + tail)
        sig, kid = t.get("signature", [""])[0], t.get("key_id", [""])[0]
        key = self._key(kid) if kid.isdigit() else None
        if key is None:
            return None
        try:
            key.verify(base64.urlsafe_b64decode(sig + "=" * (-len(sig) % 4)), head.encode(), ec.ECDSA(hashes.SHA256()))
        except (InvalidSignature, ValueError):
            return None
        return {k: v[0] for k, v in parse_qs(head).items()}


class Ads:
    """Tickets and the day's number of ads, per account and per phone; the readings go to the quota's bonus lots."""

    def __init__(self, store, quota, col: str):
        self.store, self.quota, self.col, self.lock = store, quota, col, threading.Lock()

    def _get(self, key: str) -> dict:
        d = self.store.get(self.col, "ad_" + key) or {}
        n = int(d.get("n") or 0) if d.get("day") == self.quota._day() else 0
        try:
            tickets = [[str(x[0]), str(x[1])] for x in json.loads(d.get("tickets") or "[]")]
        except (ValueError, TypeError, IndexError):
            tickets = []
        return {"n": n, "tickets": tickets}

    def _put(self, key: str, v: dict) -> None:
        self.store.put(self.col, "ad_" + key, {"day": self.quota._day(), "n": v["n"], "tickets": json.dumps(v["tickets"])})

    def left(self, keys: list) -> int:
        """How many ads this account on this phone can still watch today."""
        if not enabled():
            return 0
        with self.lock:
            return max(0, ADS_PER_DAY - max(self._get(k)["n"] for k in keys))

    def ticket(self, keys: list, uid: str) -> str:
        t = secrets.token_hex(12)
        with self.lock:
            v = self._get(keys[0])
            v["tickets"] = (v["tickets"] + [[t, keys[1]]])[-TICKETS:]
            self._put(keys[0], v)
        return uid + "." + t

    def reward(self, q: dict) -> str:
        """After a verified call from Google. «ok», or why nothing was given (always answered 200: calling again
        would change nothing)."""
        if q.get("ad_unit") != AD_UNIT:
            return "other_unit"                          # also AdMob's own test of the address
        uid, _, t = q.get("custom_data", "").rpartition(".")
        if not uid or not t or "/" in uid:
            return "no_ticket"
        with self.lock:
            u = self._get("u_" + uid)
            phone = next((p for x, p in u["tickets"] if x == t), None)
            if phone is None:
                return "no_ticket"
            d = self._get(phone)
            u["tickets"] = [x for x in u["tickets"] if x[0] != t]
            full = max(u["n"], d["n"]) >= ADS_PER_DAY
            if not full:
                u["n"] += 1
                d["n"] += 1
                self._put(phone, d)
            self._put("u_" + uid, u)
            if full:
                return "full"
            self.quota.add_bonus(uid, AD_READINGS, days=AD_DAYS)
        return "ok"

    def forget(self, uid: str) -> None:
        self.store.delete(self.col, "ad_u_" + uid)
