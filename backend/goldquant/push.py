"""Firebase Cloud Messaging (HTTP v1) for AI QUANT alerts.

What the server keeps per phone: an anonymous FCM token, the assets it follows, its one-tap price alerts and its
language. No e-mail, phone number or name. Phones re-register on every app open and every background run, so a
restart of the free server (which wipes its disk) heals itself within ~15 minutes.

Messages are DATA messages: the phone builds the localized text and removes a fired price alert from its own list.
Nothing here is a recommendation by itself: it relays price alerts the user set, a «check your idea now» wake-up when an hour closes across a level, and — only if one
ever exists — validated recommendations.

Credentials: env FIREBASE_CREDENTIALS = the service-account JSON (never logged, never returned by any endpoint).
"""
from __future__ import annotations

from .px import px

import json
import logging
import os
import sqlite3
import threading
import time
from pathlib import Path
from typing import Callable, Optional

log = logging.getLogger("goldquant.push")
FCM_SCOPE = "https://www.googleapis.com/auth/firebase.messaging"
ASSETS = ("XAU", "BTC", "ETH", "SOL", "XRP", "BNB", "DOGE")
TICK_MIN_INTERVAL = 45.0
DEDUPE_HOURS = 30


ZONE_MAX_PER_DAY = 4  # per asset and phone: an update, not a stream
WAKE_AFTER_S = 3  # seconds after the quarter hour
WAKE_SLOT_S = 900  # wake-only mode: at most one «check» per phone per quarter hour
# owner 2026-12-05 «كلما ظهرت فرصة للشراء يوقظ الخادم الهاتف»: a buy-now for a trader with cash wakes the phones that
# follow the asset at once, and again once the phone's 10-minute confirmation has passed (IdeaAlerts.CONFIRM_MS)
BUY_CONFIRM_S = 11 * 60
BUY_WAKES_PER_DAY = 8  # per asset and phone (each opportunity = up to two silent wakes)


def zone_update(d) -> Optional[dict]:
    """The price is inside a support / resistance ZONE of the hourly levels: what breaks it and what holds it.
    Conditional watch text only (built on the phone); sent once per zone per day. None without a full picture."""
    lv = getattr(d, "levels", None)
    q = getattr(d, "quote", None)
    if lv is None or q is None:
        return None
    sup = sorted(lv.supports, key=lambda l: -l.price)
    res = sorted(lv.resistances, key=lambda l: l.price)
    for side, own, opp in (("SUPPORT", sup, res), ("RESISTANCE", res, sup)):
        for i, l in enumerate(own):
            if l.zone_low <= q <= l.zone_high:
                nxt = own[i + 1].price if i + 1 < len(own) else None
                other = next((x.price for x in opp if (x.price > q if side == "SUPPORT" else x.price < q)), None)
                if nxt is None or other is None:
                    return None
                return {"side": side, "name": l.name, "low": px(l.zone_low), "high": px(l.zone_high),
                        "next": px(nxt), "other": px(other), "price": px(float(q))}
    return None



BINANCE_DATA = "https://data-api.binance.vision/api/v3/klines"
SYMBOLS = {"BTC": "BTCUSDT", "ETH": "ETHUSDT", "SOL": "SOLUSDT", "XRP": "XRPUSDT", "BNB": "BNBUSDT",
           "DOGE": "DOGEUSDT"}


def recent_extremes(asset: str, since: float, now: float, fetch=None):
    """(highest, lowest) price of 1-minute bars from `since` to `now` (max 3 h), or (None, None). Never raises."""
    sym = SYMBOLS.get(asset)
    if sym is None:
        return None, None
    since = max(since, now - 3 * 3600)
    try:
        if fetch is None:
            import httpx
            r = httpx.get(BINANCE_DATA, params={"symbol": sym, "interval": "1m", "startTime": int(since * 1000),
                                                "limit": 200}, timeout=8.0)
            r.raise_for_status()
            rows = r.json()
        else:
            rows = fetch(sym, since)
        if not rows:
            return None, None
        return max(float(k[2]) for k in rows), min(float(k[3]) for k in rows)
    except Exception:  # noqa: BLE001
        return None, None

class PushService:
    def __init__(self, data_dir: Path, creds_json: Optional[str] = None, sender: Optional[Callable] = None,
                 extremes: Optional[Callable] = None, wake_only: Optional[bool] = None):
        self.db_path = Path(data_dir) / "push.sqlite"
        self._lock = threading.Lock()
        self._creds = None
        self.project_id = None
        self.error: Optional[str] = None
        self.last_tick: Optional[float] = None
        self.prev_tick: Optional[float] = None
        # tests inject a sender: then no network unless they also inject extremes
        self.extremes = extremes or (recent_extremes if sender is None else (lambda a, since, now: (None, None)))
        self.last_sent = 0
        self._topic_slots: dict = {}
        self._buy_since: dict = {}  # asset -> when its current buy-now was first seen
        self._sender = sender  # tests inject a fake sender
        # owner 2026-12-05: the server only WAKES the phones («افحص الآن»); each phone fetches its own prices, computes
        # and writes its own notifications. No price, level or decision is looked at or sent. PUSH_WAKE_ONLY=0 restores
        # the old server-side checks (tests that inject a sender keep them by default).
        self.wake_only = (os.getenv("PUSH_WAKE_ONLY", "1") != "0") if wake_only is None and sender is None else bool(wake_only)
        raw = creds_json if creds_json is not None else os.getenv("FIREBASE_CREDENTIALS")
        if raw:
            try:
                info = json.loads(raw)
                self.project_id = info.get("project_id")
                if sender is None:
                    from google.oauth2 import service_account
                    self._creds = service_account.Credentials.from_service_account_info(info, scopes=[FCM_SCOPE])
            except Exception as exc:  # noqa: BLE001 — report the type only, never the content
                self.error = f"invalid FIREBASE_CREDENTIALS ({type(exc).__name__})"
                log.warning("push disabled: %s", self.error)
        with self._db() as c:
            c.execute("create table if not exists devices (token text primary key, assets text, alerts text, "
                      "lang text, updated real)")
            try:  # 2026-12-27: how often this phone needs a wake (a phone with indicator alerts only: once an hour)
                c.execute("alter table devices add column every real default 900")
            except sqlite3.OperationalError:
                pass
            c.execute("create table if not exists sent (token text, key text, at real, primary key (token, key))")

    @property
    def configured(self) -> bool:
        return bool(self.project_id) and (self._creds is not None or self._sender is not None) and not self.error

    def _db(self):
        self.db_path.parent.mkdir(parents=True, exist_ok=True)
        return sqlite3.connect(self.db_path, timeout=10)

    # ---------------------------------------------------------------- registration
    def register(self, token: str, assets: list, alerts: list, lang: str = "ar", every: float = WAKE_SLOT_S) -> dict:
        token = (token or "").strip()
        if not (20 <= len(token) <= 4096):
            raise ValueError("bad token")
        assets = [a for a in assets if a in ASSETS]
        clean = []
        for a in alerts[:30]:
            try:
                if a["asset"] in ASSETS and a["dir"] in ("ABOVE", "BELOW") and float(a["price"]) > 0:
                    clean.append({"asset": a["asset"], "dir": a["dir"], "price": float(a["price"]),
                                  "label": str(a.get("label", ""))[:20], "key": str(a.get("key", ""))[:80]})
            except (KeyError, TypeError, ValueError):
                continue
        every = every if every in (0, 3600) else WAKE_SLOT_S   # 0: this phone is woken through its topic
        with self._lock, self._db() as c:
            c.execute("insert or replace into devices (token, assets, alerts, lang, updated, every) values (?,?,?,?,?,?)",
                      (token, json.dumps(assets), json.dumps(clean), (lang or "ar")[:5], time.time(), every))
        return {"configured": self.configured, "assets": assets, "alerts": len(clean)}

    def unregister(self, token: str) -> None:
        with self._lock, self._db() as c:
            c.execute("delete from devices where token=?", (token,))
            c.execute("delete from sent where token=?", (token,))

    def devices(self) -> list[dict]:
        with self._db() as c:
            rows = c.execute("select token, assets, alerts, lang, every from devices").fetchall()
        return [{"token": t, "assets": json.loads(a), "alerts": json.loads(al), "lang": lg, "every": int(WAKE_SLOT_S if ev is None else ev)}
                for t, a, al, lg, ev in rows]

    def _seen(self, c, token: str, key: str) -> bool:
        return c.execute("select 1 from sent where token=? and key=?", (token, key)).fetchone() is not None

    # ---------------------------------------------------------------- sending
    def _access_token(self) -> str:
        from google.auth.transport.requests import Request
        if not self._creds.valid:
            self._creds.refresh(Request())
        return self._creds.token

    def send(self, token: str, data: dict) -> bool:
        """Returns False when the token is dead (the device is then removed)."""
        # 2026-12-31: a topic («/topics/x») is remembered by Firebase, so a server restart forgets no phone
        to = {"topic": token[8:]} if token.startswith("/topics/") else {"token": token}
        payload = {"message": {**to, "data": {k: str(v) for k, v in data.items()},
                               "android": {"priority": "high", "ttl": "3600s"}}}
        if self._sender is not None:
            return bool(self._sender(token, payload))
        import httpx
        try:
            r = httpx.post(f"https://fcm.googleapis.com/v1/projects/{self.project_id}/messages:send",
                           headers={"Authorization": f"Bearer {self._access_token()}"}, json=payload, timeout=15)
        except Exception as exc:  # noqa: BLE001
            self.error = f"send failed ({type(exc).__name__})"
            log.warning("push send failed: %s", type(exc).__name__)
            return True
        if r.status_code in (404, 410) or (r.status_code == 400 and "UNREGISTERED" in r.text):
            return False
        if r.status_code >= 300:
            log.warning("push send HTTP %s", r.status_code)
        else:
            self.error = None
        return True

    # ---------------------------------------------------------------- the periodic check
    def tick(self, get_decision: Callable[[str], object], force: bool = False,
             buy_idea: Optional[Callable[[str], Optional[dict]]] = None) -> dict:
        """Check every registered phone once; throttled so outside pings cannot spam the server."""
        now = time.time()
        if not force and self.last_tick and now - self.last_tick < TICK_MIN_INTERVAL:
            return {"skipped": True, "configured": self.configured}
        self.last_tick = now
        if not self.configured:
            return {"configured": False, "sent": 0}
        if self.wake_only:
            r = self._wake(now)
            if buy_idea is not None:
                r["buy_sent"] = self._buy_wake(now, buy_idea)
            return r
        devs = self.devices()
        need = sorted({a for d in devs for a in d["assets"]} | {al["asset"] for d in devs for al in d["alerts"]})
        decisions = {}
        for a in need:
            try:
                decisions[a] = get_decision(a)
            except Exception as exc:  # noqa: BLE001
                log.warning("push tick: decision %s failed (%s)", a, type(exc).__name__)
        # highest / lowest price since the previous check (crypto 1-minute bars), so a short spike that touched an
        # alert between two checks still counts (owner 2026-11-27: test buys sold at their target within minutes)
        since = self.prev_tick or (now - 600)
        self.prev_tick = now
        alert_assets = {al["asset"] for d in devs for al in d["alerts"]}
        ext = {a: self.extremes(a, since, now) for a in alert_assets if a in SYMBOLS}
        sent = 0
        day = time.strftime("%Y-%m-%d", time.gmtime(now))
        with self._lock, self._db() as c:
            c.execute("delete from sent where at < ?", (now - DEDUPE_HOURS * 3600,))
            for dv in devs:
                tok, msgs = dv["token"], []
                for al in dv["alerts"]:  # 1) one-tap price alerts the user set
                    d = decisions.get(al["asset"])
                    q = getattr(d, "quote", None) if d is not None else None
                    if q is None or getattr(d, "market_closed", False):
                        continue
                    hi, lo = ext.get(al["asset"]) or (None, None)
                    hit = (max(q, hi or q) >= al["price"]) if al["dir"] == "ABOVE" else (min(q, lo or q) <= al["price"])
                    key = "price|" + (al.get("key") or f"{al['asset']}|{al['dir']}|{al['price']}")
                    if hit and not self._seen(c, tok, key):
                        msgs.append((key, {"type": "price", "asset": al["asset"], "level": al["price"],
                                           "label": al["label"], "price": q, "key": al.get("key", "")}))
                for a in dv["assets"]:
                    d = decisions.get(a)
                    if d is None:
                        continue
                    b = getattr(d, "daily_brief", None)  # 2) an hour closed across a level: ask the phone to
                    # re-check its opportunity idea (owner 2026-11-25: replaces the «scenario triggered» text)
                    for e in (getattr(b, "events", None) or [])[:1] if b is not None and not d.market_closed else []:
                        key = f"check|{a}|{day}|{e.hour_utc}"
                        if not self._seen(c, tok, key):
                            msgs.append((key, {"type": "check", "asset": a}))
                    z = zone_update(d) if not getattr(d, "market_closed", False) else None  # 2b) price entered a zone
                    if z is not None:
                        key = f"zone|{a}|{day}|{z['name']}|{z['low']}"
                        n_today = c.execute("select count(*) from sent where token=? and key like ?",
                                            (tok, f"zone|{a}|{day}|%")).fetchone()[0]
                        if n_today < ZONE_MAX_PER_DAY and not self._seen(c, tok, key):
                            msgs.append((key, dict(z, type="zone", asset=a)))
                    for o in getattr(d, "outlooks", None) or []:  # 3) a VALIDATED recommendation (if ever)
                        p = o.plan
                        if p is not None and p.recommendation and p.side in ("BUY", "SELL"):
                            key = f"signal|{a}|{o.horizon}|{p.side}|{p.entry_low}|{p.entry_high}"
                            if not self._seen(c, tok, key):
                                msgs.append((key, {"type": "signal", "asset": a, "horizon": o.horizon,
                                                   "side": p.side}))
                for key, data in msgs[:5]:
                    ok = self.send(tok, data)
                    if not ok:
                        c.execute("delete from devices where token=?", (tok,))
                        break
                    c.execute("insert or replace into sent values (?,?,?)", (tok, key, now))
                    sent += 1
                    if data["type"] == "price":  # fired once: drop it on the server too
                        dv["alerts"] = [x for x in dv["alerts"] if "price|" + (x.get("key") or
                                        f"{x['asset']}|{x['dir']}|{x['price']}") != key]
                        c.execute("update devices set alerts=? where token=?", (json.dumps(dv["alerts"]), tok))
        self.last_sent = sent
        return {"configured": True, "devices": len(devs), "sent": sent}

    def _wake(self, now: float) -> dict:
        """Once per 15-minute slot (bars close on the quarter hour), a data-only «check» to every phone that follows
        something. Gold-only phones are not woken while the gold market is closed (Fri 21:00 - Sun 22:00 UTC).
        2026-12-27: a phone with indicator alerts only is woken once an hour (its candles close on the hour): Android
        slows down the urgent messages of an app that gets many of them without showing anything."""
        slot = int(now // WAKE_SLOT_S)
        gold_closed = self._gold_closed(now)
        sent = 0
        with self._lock, self._db() as c:
            c.execute("delete from sent where at < ?", (now - DEDUPE_HOURS * 3600,))
            due = []
            for dv in self.devices():
                assets = set(dv["assets"]) | {al["asset"] for al in dv["alerts"]}
                if not assets or not dv["every"] or (gold_closed and assets <= {"XAU"}):
                    continue
                key = f"wake|{int(now // dv['every'])}" + ("h" if dv["every"] == 3600 else "")
                if not self._seen(c, dv["token"], key):
                    due.append((dv["token"], key))
            for (tok, key), ok in zip(due, self._send_all([t for t, _ in due])):
                if ok:
                    c.execute("insert or replace into sent values (?, ?, ?)", (tok, key, now))
                    sent += 1
                else:  # the token is dead: forget the device
                    c.execute("delete from devices where token=?", (tok,))
        return {"configured": True, "mode": "wake", "slot": slot, "sent": sent, "topics": self._wake_topics(now, gold_closed)}

    def _wake_topics(self, now: float, gold_closed: bool) -> int:
        """2026-12-31: the same quarter-hour / hourly «check» for the phones that joined a topic (aq-w15, aq-w60; «g» = gold only)."""
        n = 0
        for name, every in (("aq-w15", WAKE_SLOT_S), ("aq-w60", 3600)):
            for topic in (name, name + "g"):
                if topic.endswith("g") and gold_closed:
                    continue
                key = (topic, int(now // every))
                with self._lock:
                    if self._topic_slots.get(topic) == key:
                        continue
                    self._topic_slots[topic] = key
                n += bool(self.send(f"/topics/{topic}", {"type": "check"}))
        return n

    def _send_all(self, tokens: list) -> list:
        """The same «check» to many phones at the same moment, so the last one does not wait for all the others."""
        if len(tokens) < 3:
            return [self.send(t, {"type": "check"}) for t in tokens]
        if self._sender is None:
            try:
                self._access_token()  # once, before the threads
            except Exception:  # noqa: BLE001 — send() reports it
                pass
        from concurrent.futures import ThreadPoolExecutor
        with ThreadPoolExecutor(8) as ex:
            return list(ex.map(lambda t: self.send(t, {"type": "check"}), tokens))

    @staticmethod
    def next_wake(now: float) -> float:
        """Seconds until the next quarter hour, plus a moment for the exchange to publish the closed candle."""
        return WAKE_SLOT_S - now % WAKE_SLOT_S + WAKE_AFTER_S

    def wake_loop(self, sleep=time.sleep) -> None:
        """2026-12-27 (owner «اجعل الاشعار يصل اسرع ما يمكن»): its own light thread, so the wake leaves seconds after the
        close and does not wait for the price refresh of the main loop."""
        while True:
            sleep(self.next_wake(time.time()))
            try:
                if self.configured and self.wake_only:
                    self._wake(time.time())
            except Exception as exc:  # noqa: BLE001
                log.warning("wake failed: %s", type(exc).__name__)

    def wake_all(self, tag: str) -> int:
        """One silent «check» to every phone that follows something (plan watch: the plan on record just changed)."""
        now = time.time()
        sent = 0
        if not self.configured:
            return 0
        with self._lock, self._db() as c:
            for dv in self.devices():
                assets = set(dv["assets"]) | {al["asset"] for al in dv["alerts"]}
                if not assets:
                    continue
                key = f"plan|{tag}"
                if self._seen(c, dv["token"], key):
                    continue
                if self.send(dv["token"], {"type": "check"}):
                    c.execute("insert or replace into sent values (?, ?, ?)", (dv["token"], key, now))
                    sent += 1
        return sent

    @staticmethod
    def _gold_closed(now: float) -> bool:
        t = time.gmtime(now)
        return t.tm_wday == 5 or (t.tm_wday == 6 and t.tm_hour < 22) or (t.tm_wday == 4 and t.tm_hour >= 21)

    def _buy_wake(self, now: float, buy_idea: Callable[[str], Optional[dict]]) -> int:
        """A new buy-now (cash, HOURS card) on an asset: a silent «check» to its followers now and again after
        BUY_CONFIRM_S if it is still there, so the phone can confirm and announce it. Nothing about it is sent."""
        devs = self.devices()
        # 2026-12-07: never XAU — gold is analysed only on the phones, with each user's own key (the server's key is a
        # free one and may not serve other people); gold followers still get the quarter-hour wake.
        assets = sorted({a for d in devs for a in d["assets"]} - {"XAU"})
        due = {}
        for a in assets:
            try:
                i = buy_idea(a)
            except Exception as exc:  # noqa: BLE001
                log.warning("push buy check %s failed (%s)", a, type(exc).__name__)
                continue
            if not i or i.get("kind") != "BUY_NOW":
                self._buy_since.pop(a, None)
                continue
            first = self._buy_since.setdefault(a, now)
            due[a] = [f"buy|{a}|{int(first)}"] + ([f"buy2|{a}|{int(first)}"] if now - first >= BUY_CONFIRM_S else [])
        sent = 0
        if not due:
            return 0
        day = time.strftime("%Y-%m-%d", time.gmtime(now))
        with self._lock, self._db() as c:
            for dv in devs:
                mark = []  # one wake covers every asset: the phone checks all it follows
                for a in sorted(set(dv["assets"]) & set(due)):
                    keys = [k for k in due[a] if not self._seen(c, dv["token"], k)]
                    n = c.execute("select count(*) from sent where token=? and key like ?",
                                  (dv["token"], f"buyday|{a}|{day}|%")).fetchone()[0]
                    if keys and n < BUY_WAKES_PER_DAY:
                        mark += keys + [f"buyday|{a}|{day}|{keys[-1]}"]
                if not mark:
                    continue
                if not self.send(dv["token"], {"type": "check"}):
                    c.execute("delete from devices where token=?", (dv["token"],))
                    continue
                for k in mark:
                    c.execute("insert or replace into sent values (?, ?, ?)", (dv["token"], k, now))
                sent += 1
        return sent

    def status(self) -> dict:
        return {"configured": self.configured, "project": self.project_id, "devices": len(self.devices()),
                "last_tick_age_s": round(time.time() - self.last_tick) if self.last_tick else None,
                "last_sent": self.last_sent, "error": self.error}
