"""our-trades-0.4 (exits-0.1 A+C): exit where the forecast failed, pause while hurt, new trades only in XAU / ETH."""
import json, sys
from datetime import datetime, timedelta, timezone
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "ledger"))
import ideas as I  # noqa: E402
import ourtrades as O  # noqa: E402

iso = lambda t: t.strftime("%Y-%m-%dT%H:%M:%SZ")  # noqa: E731
T0 = datetime(2026, 12, 15, tzinfo=timezone.utc)


def _run(d: Path, asset: str, bars: list, ideas: list):
    (d / "studies").mkdir(exist_ok=True)
    ls = []
    for h, data in ideas:
        I._append(d / I.FILE, ls, "IDEA", dict({"asset": asset, "horizon": "HOURS", "mode": "cash", "rule": "VIEW-1.1",
                  "expires": iso(T0 + timedelta(hours=h + 24)), "strength": "STRONG"}, **data), T0 + timedelta(hours=h, minutes=1))
    (d / I.BARS[asset]).write_text(json.dumps(bars))
    (d / O.STATE).write_text(json.dumps({"seq": 0, "open": [], "used": [], "last_bar": {asset: iso(T0 - timedelta(hours=1))}, "since": iso(T0),
                                         "buy_now_from": iso(T0), "buy_now_v": "0.3.1"}))
    return O.apply(str(d), now=T0 + timedelta(hours=len(bars) + 1))


def bar(h, o, hi, lo, c):
    return [iso(T0 + timedelta(hours=h)), o, hi, lo, c]


def test_time_exit_after_tmax_open_hours(tmp_path, monkeypatch):     # 0.5: the clock, not a level
    monkeypatch.setattr(O, "TMAX", 3)
    bars = [bar(0, 3700, 3701, 3699, 3700), bar(1, 3700, 3702, 3690, 3692), bar(2, 3692, 3693, 3670, 3672),
            bar(3, 3672, 3675, 3665, 3670), bar(4, 3670, 3671, 3660, 3661)]
    r = _run(tmp_path, "XAU", bars, [(0, {"kind": "BUY_NOW", "buy_at": 3700.0, "supports": [3680.0], "atr_h1": 8})])
    assert r["total"]["stopped"] == 1 and r["total"]["open"] == 0
    assert r["stops"][0]["exit"] == 3670 and r["stops"][0]["closed"] == bars[3][0]


def test_every_asset_again(tmp_path):
    bars = [bar(h, 57.9, 58.0, 57.8, 57.9) for h in range(5)]
    r = _run(tmp_path, "SOL", bars, [(0, {"kind": "BUY_NOW", "buy_at": 57.9, "supports": [57.0], "atr_h1": 0.3})])
    assert r["total"]["n"] == 1


def test_no_pause_while_hurt(tmp_path):   # 0.4.2: the pause was dropped (owner)
    bars = [bar(0, 3700, 3701, 3699, 3700), bar(1, 3700, 3700, 3683, 3684), bar(2, 3684, 3686, 3682, 3684),
            bar(3, 3684, 3690, 3683, 3685), bar(4, 3685, 3690, 3684, 3686)]
    r = _run(tmp_path, "XAU", bars, [(0, {"kind": "BUY_NOW", "buy_at": 3700.0, "supports": [3650.0], "atr_h1": 8}),
                                     (2, {"kind": "BUY_NOW", "buy_at": 3640.0, "supports": [3600.0], "atr_h1": 8})])
    assert r["total"]["n"] == 2      # a second trade opens although the 3700 one is losing


def test_recalc_once_from_since(tmp_path, monkeypatch):
    monkeypatch.setattr(O, "TMAX", 3)
    bars = [bar(0, 3700, 3701, 3699, 3700), bar(1, 3700, 3702, 3690, 3692), bar(2, 3692, 3693, 3670, 3672), bar(3, 3672, 3675, 3665, 3670)]
    _run(tmp_path, "XAU", bars, [(0, {"kind": "BUY_NOW", "buy_at": 3700.0, "supports": [3680.0], "atr_h1": 8})])
    (tmp_path / O.FILE).unlink()
    (tmp_path / O.STATE).write_text(json.dumps({"seq": 0, "open": [], "used": [], "last_bar": {}, "since": iso(T0),
                                                "buy_now_from": iso(T0), "buy_now_v": "0.3.1", "recalc": False}))
    r = O.apply(str(tmp_path), now=T0 + timedelta(hours=6))
    assert r["total"]["stopped"] == 1 and json.loads((tmp_path / O.STATE).read_text())["recalc"] is True
    assert O.apply(str(tmp_path), now=T0 + timedelta(hours=6))["total"]["n"] == 1


def test_pct_stop_before_the_clock(tmp_path):      # 0.5.1: −3 % closes it before 24 h
    bars = [bar(0, 3700, 3701, 3699, 3700), bar(1, 3700, 3702, 3690, 3692), bar(2, 3692, 3693, 3500, 3510)]   # > −5 %
    r = _run(tmp_path, "XAU", bars, [(0, {"kind": "BUY_NOW", "buy_at": 3700.0, "supports": [3680.0], "atr_h1": 8})])
    assert r["total"]["stopped"] == 1 and r["stops"][0]["exit"] == round(3700 * (1 - O.PCT / 100), 6)
