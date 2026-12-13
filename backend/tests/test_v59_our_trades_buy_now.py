"""our-trades-0.3 (owner 2026-12-13): «اشترِ الآن» is a trade, bought at the idea's own price, backfilled once."""
import json, sys
from datetime import datetime, timedelta, timezone
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "ledger"))
import ideas as I  # noqa: E402
import ourtrades as O  # noqa: E402

iso = lambda t: t.strftime("%Y-%m-%dT%H:%M:%SZ")  # noqa: E731
T0 = datetime(2026, 12, 12, tzinfo=timezone.utc)


def _setup(d: Path):
    (d / "studies").mkdir()
    I._append(d / I.FILE, [], "IDEA", {"asset": "SOL", "horizon": "HOURS", "mode": "cash", "kind": "BUY_NOW",
              "rule": "VIEW-1.1", "buy_at": 57.94, "expires": iso(T0 + timedelta(hours=29)), "strength": "STRONG"},
              T0 + timedelta(hours=5, minutes=1))
    bars = [[iso(T0 + timedelta(hours=h)), 57.9, 58.0, 57.8, 57.9] for h in range(12)]
    bars[7] = [bars[7][0], 57.9, 58.4, 57.9, 58.35]
    bars[8] = [bars[8][0], 58.35, 58.5, 58.2, 58.3]
    (d / I.BARS["SOL"]).write_text(json.dumps(bars))
    (d / O.STATE).write_text(json.dumps({"seq": 0, "open": [], "used": [], "last_bar": {"SOL": bars[-1][0]},
                                         "since": iso(T0)}))


def test_buy_now_backfilled_once(tmp_path):
    _setup(tmp_path)
    r = O.apply(str(tmp_path), now=T0 + timedelta(hours=13))
    assert r["total"]["wins"] == 1 and r["total"]["open"] == 0
    w = r["wins"][0]
    assert w["kind"] == "BUY_NOW" and w["entry"] == 57.94 and w["exit"] >= O.target("SOL", 57.94)
    assert O.apply(str(tmp_path), now=T0 + timedelta(hours=13))["total"]["n"] == 1


def test_one_buy_now_at_a_time(tmp_path):
    _setup(tmp_path)
    I._append(tmp_path / I.FILE, I._load(tmp_path / I.FILE), "IDEA", {"asset": "SOL", "horizon": "HOURS", "mode": "cash",
              "kind": "BUY_NOW", "rule": "VIEW-1.1", "buy_at": 57.9, "expires": iso(T0 + timedelta(hours=30)),
              "strength": "STRONG"}, T0 + timedelta(hours=6, minutes=1))
    r = O.apply(str(tmp_path), now=T0 + timedelta(hours=13))
    assert r["total"]["n"] == 1


def test_new_price_is_its_own_trade(tmp_path):
    _setup(tmp_path)
    (tmp_path / I.FILE).unlink()                                 # ideas in record order: 62.0 at 02:01, 57.94 at 05:01
    ls = []
    for h, px in ((2, 62.0), (5, 57.94)):
        I._append(tmp_path / I.FILE, ls, "IDEA", {"asset": "SOL", "horizon": "HOURS", "mode": "cash", "kind": "BUY_NOW",
                  "rule": "VIEW-1.1", "buy_at": px, "expires": iso(T0 + timedelta(hours=h + 24)), "strength": "STRONG"},
                  T0 + timedelta(hours=h, minutes=1))
    r = O.apply(str(tmp_path), now=T0 + timedelta(hours=13))
    assert r["total"]["n"] == 2 and r["total"]["open"] == 1     # 62.0 stays open; 57.94 is its own trade and wins


def test_reset_rebuilds_once(tmp_path):
    test_new_price_is_its_own_trade(tmp_path)
    st = json.loads((tmp_path / O.STATE).read_text())
    st.pop("buy_now_v")                                          # as a 0.3 state
    (tmp_path / O.STATE).write_text(json.dumps(st))
    r = O.apply(str(tmp_path), now=T0 + timedelta(hours=13))
    assert r["total"]["n"] == 2 and r["total"]["wins"] == 1
    assert sum(1 for e in I._load(tmp_path / O.FILE) if e["kind"] == "RESET") == 1
    assert O.apply(str(tmp_path), now=T0 + timedelta(hours=13))["total"]["n"] == 2
