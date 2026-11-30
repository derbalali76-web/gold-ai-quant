"""2026-11-30: a single bad cross-check source must not block gold; only when every check disagrees."""
from datetime import datetime, timedelta, timezone

from goldquant.providers.base import Quote
from goldquant.providers.live import MAX_DISAGREEMENT, PAXG_TOLERANCE, LiveProvider
from goldquant.providers.paxg import parse_kraken

NOW = datetime(2026, 11, 30, 4, 50, tzinfo=timezone.utc)


class P:
    meta = type("M", (), {"__dict__": {}})()

    def __init__(self, price):
        self.price = price
        from goldquant.providers.base import ProviderMeta
        self.meta = ProviderMeta(name="TwelveData", license_note="", cost="", update_interval_seconds=60, timezone="UTC",
                                 spot_or_proxy="SPOT", requires_key=True, verified=True, limits_note="")

    def quote(self, as_of):
        return Quote(self.price, NOW - timedelta(seconds=30), NOW, "TwelveData")


class C:
    last_error = "down"

    def __init__(self, price):
        self.price = price

    def quote(self):
        return None if self.price is None else Quote(self.price, NOW - timedelta(seconds=10), NOW, "chk")


def lp(primary, xaus, paxg):
    return LiveProvider(P(primary), C(xaus), [(C(paxg), PAXG_TOLERANCE)])


def test_one_bad_source_does_not_block():
    # the real case: TD 3674.4, xaus 3701.8 (0.75 %), PAXG 3663.1 (0.31 %)
    assert lp(3674.4, 3701.8, 3663.1).quote(NOW).warnings == []


def test_all_sources_disagree_blocks():
    w = lp(3674.4, 3701.8, 3730.0).quote(NOW).warnings
    assert w and "تعارض" in w[0]


def test_unanswered_check_does_not_count():
    assert lp(3674.4, 3701.8, None).quote(NOW).warnings          # only xaus answered and it disagrees
    assert lp(3674.4, None, 3670.0).quote(NOW).warnings == []    # only PAXG answered and it agrees
    w = lp(3674.4, None, None).quote(NOW).warnings
    assert w and "تعذّر" in w[0]


def test_tolerances():
    assert MAX_DISAGREEMENT == 0.003 and PAXG_TOLERANCE > MAX_DISAGREEMENT


def test_parse_kraken():
    q = parse_kraken('{"error":[],"result":{"PAXGUSD":{"a":["3663.51","1","1"],"b":["3662.64","1","1"],"c":["3663.69","0.1"]}}}', NOW)
    assert q.price == round((3663.51 + 3662.64) / 2, 2)
