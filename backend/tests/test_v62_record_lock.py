"""record-1.0 (owner 2026-12-20 «نثبته ونقفل عليه»): the «صفقاتنا» rule is locked.

Changing any value below changes what the public record means. Do it only on the owner's explicit decision, with a new
record version (new event files and a new chain) — never by editing this test alone."""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "ledger"))
import oursells as S  # noqa: E402
import ourtrades as O  # noqa: E402


def test_buy_side_rule_is_locked():
    assert O.VERSION == "our-trades-1.0" and O.RULE["record"] == "1.0" and O.RULE["locked"] == "2026-12-20"
    assert O.PCT == 5.0 and O.TMAX == 48
    assert O.target("XAU", 3000.0) == 3015.0 and abs(O.target("BTC", 100.0) - 100.65) < 1e-9
    assert str(O.FILE).endswith("our_trades_03.jsonl") and str(O.STATE).endswith("our_trades_03_state.json")


def test_sell_side_rule_is_locked():
    # record-1.1 (owner 2026-12-21 «الاقتراح 2»): + «بِع الآن», new files _04, recomputed from 2026-12-11
    assert S.VERSION == "our-sells-1.1" and S.RULE["record"] == "1.1" and S.RULE["locked"] == "2026-12-21"
    assert S.RULE["sell_now"] is True and S.SINCE == "2026-12-11T16:46:53Z"
    assert S.PCT == 5.0 and S.TMAX == 48
    assert S.target("XAU", 3000.0) == 2985.0 and abs(S.target("BTC", 100.0) - 99.35) < 1e-9
    assert str(S.FILE).endswith("our_sells_04.jsonl") and str(S.STATE).endswith("our_sells_04_state.json")
