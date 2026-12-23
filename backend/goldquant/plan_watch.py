"""Plan watch (owner 2026-12-23 «نعم نفذه مع وصول اشعار اذا تغيرت منطقة الشراء او البيع»).

The public record writes the HOURS plan once an hour (:03). When the live price breaks the zone of the current plan, or
reaches its other level first, the plan on record is out of date until the next run — up to 59 minutes. This watch asks
the ledger for a run NOW (GitHub workflow_dispatch of record.yml; the run takes ~4 min) and wakes the phones ~6 min
later, so they read the new plan and tell the user its zone changed. The rule that writes the plan does not change:
only WHEN it runs. WEEK / MONTH are not watched (decided once a day, owner rule).

Needs GH_LEDGER_TOKEN (a fine-grained token with «Actions: write» on derbalali76-web/ai-quant-ledger), set in the
server's environment by the owner — never in code or chat. Without it the watch does nothing.
"""
from __future__ import annotations

import os
import time
from typing import Callable, Optional

PLANS_URL = "https://raw.githubusercontent.com/derbalali76-web/ai-quant-ledger/main/studies/current_plans.json"
DISPATCH_URL = "https://api.github.com/repos/derbalali76-web/ai-quant-ledger/actions/workflows/record.yml/dispatches"
CHECK_EVERY = 60.0          # seconds between price checks
PLANS_TTL = 120.0           # the plans file is read again at most every 2 min
MIN_GAP = 15 * 60.0         # at most one extra run every 15 min (all assets together)
WAKE_AFTER = 6 * 60.0       # the run takes ~4 min; the phones are woken after it


def broken(plan: dict, asset: str, price: float) -> Optional[str]:
    """'BROKEN' when the price went through the plan's zone, 'OTHER' when it reached the other level first, else None."""
    lv, fc = plan.get("level"), plan.get("forecast")
    if lv is None or fc not in ("UP", "DOWN"):
        return None
    lv = float(lv)
    tol = (15.0 if asset == "XAU" else lv * 0.0065) * 0.1
    if fc == "DOWN":   # buy zone below: broken under its bottom
        if price < float(plan.get("zone_low") or lv) - tol:
            return "BROKEN"
    elif price > float(plan.get("zone_high") or lv) + tol:   # sell zone above: broken over its top
        return "BROKEN"
    ot = plan.get("other")
    if ot is not None and (price >= float(ot) if fc == "DOWN" else price <= float(ot)):
        return "OTHER"
    return None


class PlanWatch:
    def __init__(self, token: Optional[str] = None, get=None, post=None, clock: Callable[[], float] = time.time):
        self.token = token if token is not None else os.environ.get("GH_LEDGER_TOKEN", "").strip()
        if get is None or post is None:
            import httpx
            get, post = get or httpx.get, post or httpx.post
        self.get, self.post, self.clock = get, post, clock
        self.plans: dict = {}
        self.plans_at = 0.0
        self.checked_at = 0.0
        self.last_dispatch = 0.0
        self.done: set = set()           # plan seq numbers already acted on
        self.wake_at: Optional[float] = None
        self.last: dict = {}             # what happened last (for /push/status style debugging)

    @property
    def enabled(self) -> bool:
        return bool(self.token)

    def _load(self, now: float) -> None:
        if now - self.plans_at < PLANS_TTL:
            return
        self.plans_at = now
        try:
            r = self.get(PLANS_URL, timeout=15, headers={"Cache-Control": "no-cache"})
            if getattr(r, "status_code", 200) == 200:
                self.plans = (r.json() or {}).get("plans") or {}
        except Exception:  # noqa: BLE001 — the next check tries again
            pass

    def _dispatch(self) -> bool:
        try:
            r = self.post(DISPATCH_URL, json={"ref": "main"}, timeout=15,
                          headers={"Authorization": f"Bearer {self.token}", "Accept": "application/vnd.github+json"})
            return getattr(r, "status_code", 0) in (200, 201, 204)
        except Exception:  # noqa: BLE001
            return False

    def step(self, prices: dict, wake: Optional[Callable[[], object]] = None) -> dict:
        """prices = {asset: live price}. Returns what was done (dispatched assets, woke)."""
        now = self.clock()
        out = {"dispatched": [], "woke": False}
        if self.wake_at is not None and now >= self.wake_at:
            self.wake_at = None
            if wake is not None:
                try:
                    wake(); out["woke"] = True
                except Exception:  # noqa: BLE001
                    pass
        if not self.enabled or now - self.checked_at < CHECK_EVERY:
            return out
        self.checked_at = now
        self._load(now)
        hits = []
        for a, px in prices.items():
            if px is None:
                continue
            for mode in ("cash", "holder"):
                p = (self.plans.get(a) or {}).get(mode)
                if not p or p.get("rule") != "VIEW-1.1" or p.get("seq") in self.done:
                    continue
                why = broken(p, a, float(px))
                if why:
                    hits.append((a, p.get("seq"), why))
        if hits and now - self.last_dispatch >= MIN_GAP and self._dispatch():
            self.last_dispatch = now
            self.wake_at = now + WAKE_AFTER
            for a, seq, why in hits:
                self.done.add(seq)
                out["dispatched"].append(f"{a}:{why}")
            self.last = {"at": now, "hits": out["dispatched"]}
        return out
