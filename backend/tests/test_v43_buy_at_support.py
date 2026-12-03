"""beginner-ideas-0.5: «اشترِ عند الدعم» (hours, cash) mirrors SimpleAdvice.atSupport."""
import importlib.util
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
spec = importlib.util.spec_from_file_location("ideas05", ROOT / "ledger" / "ideas.py")
I = importlib.util.module_from_spec(spec); sys.modules["ideas05"] = I; spec.loader.exec_module(I)

STRONG = {"price": 70.5, "zone_low": 70.3, "zone_high": 70.6, "tests": 3, "timeframes": ["H1", "H4"]}
WEAK = {"price": 68.5, "zone_low": 68.3, "zone_high": 68.6, "tests": 1, "timeframes": ["H1"]}
Z = [STRONG, WEAK]


def d(trend, p, zones=Z, bp=None, btc=None):
    return I.decide(trend, p, [z["price"] for z in zones], [75.0], False, "SOL", 0.4, btc, bp, zones)


def test_version():
    assert I.VERSION == "beginner-ideas-0.5.1"


def test_wait_for_strong_support():
    i = d("UP", 71.5)
    assert i["kind"] == "WAIT_DIP" and i["buy_at"] == 70.6 and i["strong"] is True
    assert abs(i["sell_at"] - 70.6 * 1.0065) < 1e-9 and abs(i["invalid"] - (70.3 - 0.2)) < 1e-9
    assert abs(i["p_reach"] - round(I.reach_prob(0.9 / 0.4), 4)) < 1e-9 and i["p_bounce"] == 0.60


def test_at_zone_buys_now_and_filters():
    assert d("SIDEWAYS", 70.65)["kind"] == "BUY_NOW"
    assert d("UP", 70.65, bp=0.4)["note"] == "SELLERS"
    assert d("UP", 70.65, btc="DOWN")["kind"] == "WAIT_DIP"


def test_best_chance_wins_not_just_strength():
    closer = {"price": 71.0, "zone_low": 70.9, "zone_high": 71.1, "tests": 1, "timeframes": ["H1"]}
    # strong 70.6 is 2.5 ATR away (reach 0.44 x 0.60 = 0.26) vs weak 71.1 at 1.25 ATR (0.68 x 0.46 = 0.31)
    assert d("UP", 71.6, [closer, STRONG])["buy_at"] == 71.1
    far = {"price": 67.4, "zone_low": 67.2, "zone_high": 67.46, "tests": 5, "timeframes": ["H4", "D1"]}
    near = {"price": 71.5, "zone_low": 71.4, "zone_high": 71.6, "tests": 1, "timeframes": ["H1"]}
    assert d("UP", 72.07, [near, far])["buy_at"] == 71.6
    # a strong support close enough still wins over a weak one right below the price
    assert d("UP", 70.9, [{"price": 70.8, "zone_low": 70.75, "zone_high": 70.85, "tests": 1, "timeframes": ["H1"]}, STRONG])["buy_at"] == 70.6
    w = d("UP", 69.5, [WEAK])
    assert w["strong"] is False and w["p_bounce"] == 0.46 and w["p_break"] == 0.53


def test_down_trend_waits_and_holder_untouched():
    assert d("DOWN", 71.5)["kind"] == "WAIT"
    h = I.decide("UP", 71.5, [70.5], [75.0], True, "SOL", 0.4, None, None, Z)
    assert "strong" not in h


def test_no_zones_keeps_old_rule():
    assert "strong" not in I.decide("UP", 71.5, [70.5], [75.0], False, "SOL", 0.4)


def test_reach_matches_app_table():
    assert I.reach_prob(1.0) == 0.74 and I.reach_prob(0) == 1.0
    ps = [I.reach_prob(k / 10) for k in range(0, 80)]
    assert all(a >= b for a, b in zip(ps, ps[1:]))


def test_support_buy_stats():
    lines = []
    for seq, (kind, strong, exit_) in enumerate([("WAIT_DIP", True, "TARGET"), ("WAIT_DIP", True, "NOT_FILLED"),
                                                ("BUY_NOW", True, "STOP"), ("WAIT_DIP", False, "TARGET")]):
        lines.append({"seq": 2 * seq, "kind": "IDEA", "data": {"version": I.VERSION, "kind": kind, "strong": strong,
                                                              "p_reach": 0.7 if kind == "WAIT_DIP" else 1.0, "p_bounce": 0.6 if strong else 0.46}})
        lines.append({"seq": 2 * seq + 1, "kind": "IDEA_RESULT", "data": {"ref": 2 * seq, "kind": kind, "horizon": "HOURS", "outcome": "SCORED",
                     "result": {"exit": exit_, "edge_pct": 0.1, "idea_pct": 0.1, "alt_pct": 0.0, "success": True}}})
    sb = I.stats(lines)["support_buy"]
    assert sb["strong"]["dips"] == 2 and sb["strong"]["reach_happened"] == 0.5
    assert sb["strong"]["bought"] == 2 and sb["strong"]["bounce_happened"] == 0.5 and sb["strong"]["broke"] == 0.5
    assert sb["weak"]["bounce_happened"] == 1.0


def test_no_level_on_the_wrong_side_of_the_price():
    # 2026-12-03: SOL 65.24 above its only resistance 64.82 → the holder target is not 64.82
    h = I.decide("DOWN", 65.24, [64.16], [64.82], True, "SOL", 0.3)
    assert h["sell_at"] is None or h["sell_at"] >= 65.24      # sell now (= price) or a target above it
    assert h["kind"] != "NONE"
    # cash, price under every support: the buy level is under the price
    c = I.decide("UP", 60.0, [64.16], [64.82], False, "SOL", 0.3)
    assert c["buy_at"] is None or c["buy_at"] <= 60.0
