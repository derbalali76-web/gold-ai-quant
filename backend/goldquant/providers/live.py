"""Composite LIVE provider: Twelve Data primary + xaus.com independent quote cross-check."""
from __future__ import annotations

from datetime import datetime
from typing import Optional

from .base import Bars, MarketDataProvider, ProviderMeta, Quote
from .twelvedata import TwelveDataProvider
from .paxg import PaxgSpot  # noqa: F401  (re-exported for api)
from .xaus import XausSpot

MAX_DISAGREEMENT = 0.003  # 0.3 % (spot vs spot)
PAXG_TOLERANCE = 0.012    # 1.2 % (PAXG is a token: it can trade a little off spot)
MAX_CHECK_AGE_S = 300


class LiveProvider(MarketDataProvider):
    """Primary quote + independent cross-checks. The price is flagged as doubtful only when EVERY check that answered
    disagrees with it (2026-11-30: one bad check source, xaus.com, blocked gold for days while the owner's broker and
    PAXG agreed with the primary)."""

    def __init__(self, primary: TwelveDataProvider, checker: XausSpot | None = None, extra: list | None = None):
        self.primary = primary
        self.checkers = [(c, MAX_DISAGREEMENT) for c in ([checker] if checker is not None else [])] + list(extra or [])
        self.meta = ProviderMeta(**{**primary.meta.__dict__, "name": primary.meta.name})
        self.last_cross_check: dict = {}

    @property
    def checker(self):
        return self.checkers[0][0] if self.checkers else None

    def quote(self, as_of: datetime) -> Optional[Quote]:
        q = self.primary.quote(as_of)
        if q is None or not self.checkers:
            return q
        seen, agree, worst = [], False, 0.0
        for chk, tol in self.checkers:
            c = chk.quote()
            name = getattr(getattr(chk, "meta", None), "name", "check")
            if c is None:
                seen.append({"source": name, "ok": False, "error": getattr(chk, "last_error", None)})
                continue
            diff = abs(c.price - q.price) / q.price
            age = abs((c.observed_at - q.observed_at).total_seconds())
            seen.append({"source": name, "ok": True, "other": c.price, "rel_diff": round(diff, 5), "time_gap_s": age,
                         "tolerance": tol})
            if age > MAX_CHECK_AGE_S or diff <= tol:
                agree = True
            else:
                worst = max(worst, diff)
        answered = [x for x in seen if x["ok"]]
        self.last_cross_check = {"ok": bool(answered), "checks": seen, "agree": agree}
        if not answered:
            q.warnings.append("تعذّر التحقق المتقاطع من السعر")
        elif not agree:
            q.warnings.append(f"تعارض بين مصدري السعر ({worst:.2%}) — البيانات مشكوك فيها")
        return q

    def bars(self, timeframe: str, as_of: datetime, count: int) -> Optional[Bars]:
        return self.primary.bars(timeframe, as_of, count)
