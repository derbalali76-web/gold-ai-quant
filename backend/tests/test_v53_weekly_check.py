"""weekly_check.py (2026-12-07): the Monday numbers, computed by the ledger itself."""
import importlib.util
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
spec = importlib.util.spec_from_file_location("weekly_check", ROOT / "ledger" / "weekly_check.py")
W = importlib.util.module_from_spec(spec); spec.loader.exec_module(W)


def test_numbers(tmp_path):
    st = tmp_path / "studies"; st.mkdir()
    lines, seq = [], 0

    def add(kind, data):
        nonlocal seq
        seq += 1
        lines.append({"kind": kind, "seq": seq, "data": data, "recorded_at": "2026-12-07T00:00:00Z"})
        return seq
    base = {"horizon": "HOURS", "mode": "cash", "version": "beginner-ideas-0.5.1", "strong": True,
            "p_reach": 0.5, "p_bounce": 0.6, "p_break": 0.3}
    r = add("IDEA", dict(base, asset="BTC", kind="WAIT_DIP", buy_at=100.0))
    add("IDEA_RESULT", {"ref": r, "result": {"exit": "TARGET", "idea_pct": 0.65}})
    r = add("IDEA", dict(base, asset="XAU", kind="WAIT_DIP", buy_at=4000.0, strong=False))
    add("IDEA_RESULT", {"ref": r, "result": {"exit": "NOT_FILLED", "idea_pct": 0.0}})
    r = add("IDEA", dict(base, asset="XAU", kind="BUY_NOW", price=4000.0))
    add("IDEA_RESULT", {"ref": r, "result": {"exit": "STOP", "idea_pct": -1.0}})
    r = add("IDEA", dict(base, asset="ETH", kind="WAIT_DIP", buy_at=1.0, version="beginner-ideas-0.4"))
    add("IDEA_RESULT", {"ref": r, "result": {"exit": "TARGET", "idea_pct": 5.0}})  # older version: not counted
    (st / "beginner_ideas.jsonl").write_text("\n".join(json.dumps(x) for x in lines) + "\n")
    (st / "beginner_ideas_stats.json").write_text(json.dumps({"btc_filter": {"n": 120, "shown_mean_edge_pct": 0.1,
                                                                             "shadow_mean_edge_pct": 0.2, "verdict": "DOES_NOT_HELP"}}))
    assert W.main(["x", str(tmp_path)]) == 0
    o = json.loads((st / "weekly_check.json").read_text())
    b = o["support_buy"]["all"]
    assert (b["placed"], b["filled"], b["trades"]) == (2, 1, 2)
    assert b["target_share"] == 0.5 and b["net"]["n"] == 2
    assert abs(b["net"]["mean_net_pct"] - ((0.65 - 0.15) + (-1.0 - 0.05)) / 2) < 1e-3
    assert o["btc_filter"]["remove_suggested"] is True
    assert o["support_buy"]["ready_to_sell"] is False and "98 trades" in o["support_buy"]["missing"][0]
    assert o["support_buy"]["by_asset"]["XAU"]["trades"] == 1
