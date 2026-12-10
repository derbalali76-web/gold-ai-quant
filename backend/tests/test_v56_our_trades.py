"""our-trades-0.1 (owner 2026-12-09): a trade each time the app said «اشترِ عند X»; WIN after +T then trailing, else OPEN."""
import json
import sys
from datetime import datetime, timedelta, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "ledger"))
import ideas as I  # noqa: E402
import ourtrades as OT  # noqa: E402

T0 = datetime(2026, 12, 10, 0, tzinfo=timezone.utc)


def _iso(t):
    return t.strftime("%Y-%m-%dT%H:%M:%SZ")


def _bars(rows):
    return [[_iso(T0 + timedelta(hours=k)), *r] for k, r in enumerate(rows)]


def test_win_after_target_and_trailing_and_open_without_stop(tmp_path):
    lines = []
    idea = {"asset": "SOL", "horizon": "HOURS", "mode": "cash", "kind": "WAIT_DIP", "rule": "VIEW-1.1", "buy_at": 100.0,
            "expires": _iso(T0 + timedelta(hours=24)), "strength": "STRONG", "version": "beginner-ideas-1.2"}
    I._append(tmp_path / I.FILE, lines, "IDEA", idea, T0)
    f = tmp_path / I.BARS["SOL"]
    f.write_text(json.dumps(_bars([[101, 101.5, 100.5, 101]])))
    OT.apply(str(tmp_path), T0 + timedelta(hours=1))                 # first run: starts here, no backfill
    rows = [[101, 101.5, 100.5, 101],
            [100.6, 100.8, 99.8, 100.2],      # touches 100: OPEN at 100
            [100.2, 100.9, 100.1, 100.8],     # +0.65 % = 100.65 reached: trailing starts (peak 100.9)
            [100.8, 101.6, 100.9, 101.5],     # peak 101.6 — trail 101.19
            [101.5, 101.5, 101.0, 101.1]]     # falls under 101.19: WIN, sold 101.19 (> target: «waited»)
    f.write_text(json.dumps(_bars(rows)))
    out = OT.apply(str(tmp_path), T0 + timedelta(hours=6))
    assert out["total"]["wins"] == 1 and out["total"]["open"] == 0
    w = out["wins"][0]
    assert w["entry"] == 100.0 and abs(w["exit"] - 101.1936) < 1e-3 and w["waited"] and w["pnl_pct"] > 0.9
    assert w["strength"] == "STRONG"
    # a second idea: bought, the price breaks down — it stays OPEN, with its loss now
    I._append(tmp_path / I.FILE, lines, "IDEA", dict(idea, buy_at=99.0, expires=_iso(T0 + timedelta(hours=40))),
              T0 + timedelta(hours=6))
    rows += [[101.0, 101.0, 98.9, 99.0], [99.0, 99.1, 95.0, 95.5]]
    f.write_text(json.dumps(_bars(rows)))
    out = OT.apply(str(tmp_path), T0 + timedelta(hours=8))
    assert out["total"]["open"] == 1 and out["open"][0]["entry"] == 99.0 and out["open"][0]["now_pct"] < -3
    t = out["total"]
    assert abs(t["net_pct"] - (t["realized_pct"] + t["open_now_pct"])) < 1e-6 and t["win_rate"] == 0.5
    # the same idea never opens a second trade
    rows += [[95.5, 99.5, 95.0, 99.2], [99.2, 99.3, 98.5, 99.0]]
    f.write_text(json.dumps(_bars(rows)))
    out = OT.apply(str(tmp_path), T0 + timedelta(hours=10))
    assert out["total"]["n"] == 2
    assert [e["kind"] for e in I._load(tmp_path / OT.FILE)] == ["OPEN", "WIN", "OPEN"]


def test_after_the_target_it_never_sells_under_the_target(tmp_path):
    """owner 2026-12-10 «نعم»: once +T is reached the sale is at the target at worst."""
    lines = []
    idea = {"asset": "XAU", "horizon": "HOURS", "mode": "cash", "kind": "WAIT_DIP", "rule": "VIEW-1.1", "buy_at": 3775.0,
            "expires": _iso(T0 + timedelta(hours=24)), "strength": "STRONG", "version": "beginner-ideas-1.2"}
    I._append(tmp_path / I.FILE, lines, "IDEA", idea, T0)
    f = tmp_path / I.BARS["XAU"]
    f.write_text(json.dumps(_bars([[3780, 3781, 3779, 3780]])))
    OT.apply(str(tmp_path), T0 + timedelta(hours=1))
    rows = [[3780, 3781, 3779, 3780], [3778, 3779, 3774, 3776],   # bought 3775
            [3776, 3791, 3776, 3790],                              # target 3790 reached, peak 3791 (trail 3783 → floor 3790)
            [3790, 3790, 3784, 3785]]                              # falls: sold at the target 3790, not 3783
    f.write_text(json.dumps(_bars(rows)))
    out = OT.apply(str(tmp_path), T0 + timedelta(hours=5))
    w = out["wins"][0]
    assert w["exit"] == 3790.0 and not w["waited"]
