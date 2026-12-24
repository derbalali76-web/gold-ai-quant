"""record-1.0 (owner 2026-12-20 «نثبته ونقفل عليه»): the «صفقاتنا» rule is locked.

Changing any value below changes what the public record means. Do it only on the owner's explicit decision, with a new
record version (new event files and a new chain) — never by editing this test alone."""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "ledger"))
import oursells as S  # noqa: E402
import ourtrades as O  # noqa: E402


def test_buy_side_rule_is_locked():
    # record-1.2 (owner 2026-12-23): no WEAK «now», the same call within 6 h once, recomputed in new files _04
    assert O.VERSION == "our-trades-1.3" and O.RULE["record"] == "1.3" and O.RULE["locked"] == "2026-12-24" and O.RULE["noise_filter"] is True
    assert O.RULE["weak_now"] is False and O.RULE["same_call_hours"] == 6 and O.SINCE == "2026-12-09T21:08:56Z"
    assert O.PCT == 5.0 and O.TMAX == 48
    assert O.target("XAU", 3000.0) == 3015.0 and abs(O.target("BTC", 100.0) - 100.65) < 1e-9
    assert str(O.FILE).endswith("our_trades_05.jsonl") and str(O.STATE).endswith("our_trades_05_state.json")


def test_sell_side_rule_is_locked():
    # record-1.1 (owner 2026-12-21 «الاقتراح 2»): + «بِع الآن», new files _04, recomputed from 2026-12-11
    assert S.VERSION == "our-sells-1.3" and S.RULE["record"] == "1.3" and S.RULE["locked"] == "2026-12-24" and S.RULE["noise_filter"] is True
    assert S.RULE["weak_now"] is False and S.RULE["same_call_hours"] == 6
    assert S.RULE["sell_now"] is True and S.SINCE == "2026-12-11T16:46:53Z"
    assert S.PCT == 5.0 and S.TMAX == 48
    assert S.target("XAU", 3000.0) == 2985.0 and abs(S.target("BTC", 100.0) - 99.35) < 1e-9
    assert str(S.FILE).endswith("our_sells_06.jsonl") and str(S.STATE).endswith("our_sells_06_state.json")


def test_record_13_frozen_until_february():
    """Owner 2026-12-24: record-1.3 is frozen for 6 weeks — no rule change before 2027-02-04. Changing a rule before then
    means the owner explicitly lifted the freeze; this test has to be edited with his words."""
    import datetime as _dt
    for M in (O, S):
        assert M.RULE["live_since"] == "2026-12-24" and M.RULE["frozen_until"] == "2027-02-04"
        if _dt.date.today() < _dt.date(2027, 2, 4):
            assert M.RULE["record"] == "1.3"
