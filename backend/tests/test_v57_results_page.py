"""results-page-0.1 (owner 2026-12-10): the public page counts what the record says, nothing estimated."""
import importlib.util
import sys
from datetime import datetime, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
spec = importlib.util.spec_from_file_location("results57", ROOT / "ledger" / "results.py")
R = importlib.util.module_from_spec(spec); sys.modules["results57"] = R; spec.loader.exec_module(R)
NOW = datetime(2026, 12, 10, 18, tzinfo=timezone.utc)


def idea(seq, h="HOURS", fc="UP", exp="2026-12-11T00:00:00Z", asset="XAU"):
    return {"kind": "IDEA", "seq": seq, "recorded_at": "2026-12-10T10:00:00Z",
            "data": {"asset": asset, "horizon": h, "mode": "cash", "rule": "VIEW-1.1", "forecast": fc, "level": 3800.0,
                     "expires": exp}}


def res(ref, out, h="HOURS"):
    return {"kind": "IDEA_RESULT", "data": {"ref": ref, "asset": "XAU", "horizon": h, "mode": "cash",
                                            "result": {"forecast": out}}}


def test_counts_right_wrong_neither_and_running():
    lines = [idea(1, exp="2026-12-09T00:00:00Z"), res(1, "TARGET"), idea(2, exp="2026-12-09T00:00:00Z"), res(2, "STOP"),
             idea(3, exp="2026-12-09T00:00:00Z"), res(3, "NEITHER"), idea(4, "WEEK", "DOWN", "2026-12-17T00:00:00Z")]
    d = R.build(lines, NOW)
    assert d["frames"]["HOURS"] == {"right": 1, "wrong": 1, "neither": 1, "n": 3, "pct": 33}
    assert d["frames"]["WEEK"]["n"] == 0 and [r["horizon"] for r in d["running"]] == ["WEEK"]
    assert d["latest"][0]["outcome"] == "neither"


def test_a_newer_plan_without_forecast_ends_the_running_one():
    old = idea(1)
    new = idea(2); new["data"]["forecast"] = None
    assert R.build([old, new], NOW)["running"] == []
