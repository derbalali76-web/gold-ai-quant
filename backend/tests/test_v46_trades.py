"""«صفقاتنا»: every buy-then-sell / sell-then-buy idea as a trade with its duration (ledger/trades.py)."""
import importlib.util
import sys
from datetime import datetime, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "ledger"))
spec = importlib.util.spec_from_file_location("trades01", ROOT / "ledger" / "trades.py")
T = importlib.util.module_from_spec(spec); sys.modules["trades01"] = T; spec.loader.exec_module(T)

REC = datetime(2026, 12, 2, 0, tzinfo=timezone.utc)


def b(h, o, hi, lo, c):
    return [f"2026-12-02T{h:02d}:00:00Z", o, hi, lo, c]


def test_buy_now_target_and_duration():
    t = T.trade({"kind": "BUY_NOW", "asset": "SOL", "price": 100.0, "sell_at": 100.65, "invalid": 98.0},
                REC, [b(0, 100, 100.3, 99.8, 100.1), b(1, 100.1, 100.7, 100, 100.6)])
    assert t["exit_why"] == "TARGET" and t["exit"] == 100.65 and t["minutes"] == 120 and t["side"] == "BUY_FIRST"
    assert t["result_pct"] < 0.65                       # fees taken


def test_dip_not_reached_is_no_trade_and_stop_is_a_loss():
    idea = {"kind": "WAIT_DIP", "asset": "SOL", "buy_at": 98.0, "sell_at": 98.64, "invalid": 97.0}
    assert T.trade(idea, REC, [b(0, 100, 100.5, 99, 99.5)]) is None
    t = T.trade(idea, REC, [b(0, 100, 100, 97.9, 98.2), b(1, 98.2, 98.3, 96.5, 96.8)])
    assert t["entry"] == 98.0 and t["exit_why"] == "STOP" and t["result_pct"] < 0 and t["entry_at"] == "2026-12-02T00:00:00Z"


def test_sell_then_buy():
    t = T.trade({"kind": "SELL_REBUY", "asset": "XAU", "price": 3700.0, "buy_at": 3680.0},
                REC, [b(0, 3700, 3705, 3690, 3695), b(1, 3695, 3696, 3679, 3685)])
    assert t["side"] == "SELL_FIRST" and t["exit"] == 3680.0 and t["result_pct"] > 0 and t["exit_why"] == "TARGET"
