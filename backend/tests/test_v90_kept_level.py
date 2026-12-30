"""kept-1.0: the buy level once said does not run away from the price (owner 2026-12-29)."""
import sys
from datetime import datetime, timedelta, timezone
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "ledger"))
import kept  # noqa: E402

T0 = datetime(2026, 12, 28, 5, tzinfo=timezone.utc)
iso = lambda t: t.strftime("%Y-%m-%dT%H:%M:%SZ")  # noqa: E731


def idea(seq, h, kind, lv, other, a="XAU", lo=None):
    t = T0 + timedelta(hours=h, minutes=3)
    return {"kind": "IDEA", "seq": seq, "recorded_at": iso(t), "data": {
        "asset": a, "horizon": "HOURS", "mode": "cash", "rule": "VIEW-1.1", "kind": kind, "level": lv, "other": other,
        "zone_low": lo if lo is not None else lv - 6, "zone_high": lv, "invalid": lv - 12, "strength": "STRONG", "price": lv + 20,
        "expires": iso(t + timedelta(hours=24))}}


def bars(xs, start=0):
    return [[iso(T0 + timedelta(hours=start + i)), x[0], x[1], x[2], x[3]] for i, x in enumerate(xs)]


def run(ideas, bs, h, a="XAU"):
    return kept.build(ideas, lambda x: bs if x == a else [], T0 + timedelta(hours=h, minutes=5)).get(a)


FAR = (3600, 3604, 3596, 3600)


def test_the_level_does_not_run_away():      # 28 December: 3589 → 3575 → 3571 while the price came down
    i = [idea(1, 0, "WAIT_DIP", 3589.38, 3626), idea(2, 1, "WAIT_DIP", 3575.65, 3626), idea(3, 2, "WAIT_DIP", 3571.3, 3612)]
    k = run(i, bars([FAR, FAR, FAR]), 3)
    assert k["level"] == 3589.38 and k["seq"] == 1 and not k["touched"] and not k["recorded"]


def test_a_nearer_level_replaces_it():
    i = [idea(1, 0, "WAIT_DIP", 3575.65, 3626), idea(2, 1, "WAIT_DIP", 3589.38, 3626)]
    k = run(i, bars([FAR, FAR]), 2)
    assert k["level"] == 3589.38 and k["recorded"]


def test_it_stays_while_the_forecast_turns_up():
    i = [idea(1, 0, "WAIT_DIP", 3589.38, 3626), idea(2, 1, "BUY_NOW", 3613, 3575)]
    assert run(i, bars([FAR, FAR]), 2)["level"] == 3589.38


def test_touched_then_gone_and_not_said_again_at_once():
    i = [idea(1, 0, "WAIT_DIP", 3589.38, 3640)]
    inside = (3595, 3596, 3586, 3588)
    k = run(i, bars([FAR, inside]), 2)
    assert k["touched"] and k["level"] == 3589.38            # still in the zone: the card keeps saying so
    assert run(i, bars([FAR, inside, (3588, 3603, 3587, 3602)]), 3) is None
    assert run(i + [idea(2, 3, "WAIT_DIP", 3588, 3640)], bars([FAR, inside, (3588, 3603, 3587, 3602), FAR]), 4) is None
    assert run(i + [idea(2, 3, "WAIT_DIP", 3571, 3640)], bars([FAR, inside, (3588, 3603, 3587, 3602), FAR]), 4)["level"] == 3571


def test_ends_under_the_zone_at_the_other_level_and_after_a_day():
    i = [idea(1, 0, "WAIT_DIP", 3589.38, 3626)]
    assert run(i, bars([FAR, (3595, 3596, 3570, 3572)]), 2) is None
    assert run(i, bars([FAR, (3600, 3627, 3599, 3620)]), 2) is None
    assert run(i, bars([FAR] * 23), 23) is not None
    assert run(i, bars([FAR] * 26), 26) is None


def test_gold_and_sol_only_and_a_broken_run_never_stops_the_record(tmp_path):
    assert kept.ASSETS == ("XAU", "SOL")
    i = [idea(1, 0, "WAIT_DIP", 100.0, 110.0, a="BTC")]
    assert kept.build(i, lambda x: [], T0 + timedelta(hours=1)) == {}


def test_a_touch_of_yesterday_does_not_free_the_level_of_today():      # 29 December: 3593 → 3575 at 3594
    i = [idea(1, 0, "WAIT_DIP", 3595.51, 3640), idea(2, 12, "WAIT_DIP", 3593.37, 3640), idea(3, 16, "WAIT_DIP", 3575.65, 3621)]
    bs = bars([FAR, (3598, 3599, 3594, 3595), (3595, 3606, 3595, 3605)] + [(3612, 3616, 3606, 3611)] * 13 + [(3611, 3612, 3594.5, 3595)])
    assert run(i, bs, 17)["level"] == 3593.37


# ---------------------------------------------------------------- zones-1.0 (owner 2026-12-30)
def view(seq, h, fc, lv, other, a="XAU"):
    e = idea(seq, h, "WAIT_DIP" if fc == "DOWN" else "BUY_NOW", lv, other, a)
    e["data"].update({"forecast": fc, "zone_low": lv - 6 if fc == "DOWN" else lv, "zone_high": lv if fc == "DOWN" else lv + 8})
    return e


def two(ideas, bs, h, a="XAU"):
    return kept.zones(ideas, lambda x: bs if x == a else [], T0 + timedelta(hours=h, minutes=5)).get(a, {})


def test_both_zones_come_from_one_idea():
    z = two([view(1, 0, "DOWN", 3589, 3626)], bars([FAR]), 1)
    assert (z["buy"]["level"], z["buy"]["far"], z["sell"]["level"], z["sell"]["far"]) == (3589, 3574, 3626, 3641)
    assert z["buy"]["recorded"] and not z["sell"]["recorded"]
    z = two([view(1, 0, "UP", 3626, 3575)], bars([FAR]), 1)
    assert (z["buy"]["level"], z["sell"]["level"], z["sell"]["far"]) == (3575, 3626, 3641) and z["sell"]["recorded"]


def test_neither_zone_runs_away_from_gold():
    z = two([view(1, 0, "UP", 3626, 3575), view(2, 1, "UP", 3640, 3589), view(3, 2, "DOWN", 3575, 3655)], bars([FAR] * 3), 3)
    assert z["sell"]["level"] == 3626 and z["buy"]["level"] == 3589


def test_the_entered_sell_zone_stays_until_the_price_leaves_it():
    i = [view(1, 0, "UP", 3626, 3575)]
    inside = (3620, 3628, 3619, 3627)
    z = two(i + [view(2, 2, "UP", 3645, 3609)], bars([FAR, inside]), 2)
    assert z["sell"]["level"] == 3626 and z["sell"]["touched"]
    z = two(i + [view(2, 2, "UP", 3645, 3609)], bars([FAR, inside, (3627, 3628, 3617, 3618)]), 3)
    assert z["sell"]["level"] == 3645                       # it left: the next one


def test_a_coin_follows_the_latest_idea_but_keeps_an_entered_zone():
    far = (100, 101, 99.5, 100)
    a = [view(1, 0, "DOWN", 98.0, 103.0, "BTC"), view(2, 1, "DOWN", 97.0, 103.0, "BTC")]
    for e in a:
        e["data"]["zone_low"] = e["data"]["level"] - 0.5
    assert two(a, bars([far, far]), 2, "BTC")["buy"]["level"] == 97.0
    b = [a[0], view(3, 2, "DOWN", 95.0, 103.0, "BTC")]
    assert two(b, bars([far, (99, 99, 97.8, 97.9)]), 2, "BTC")["buy"]["level"] == 98.0
    assert two(b, bars([far, (99, 99, 97.8, 97.9), (97.9, 100, 97.8, 99.9)]), 3, "BTC")["buy"]["level"] == 95.0


def test_a_zone_the_price_went_through_is_not_said_again():
    z = two([view(1, 0, "DOWN", 3589, 3626)], bars([FAR, (3595, 3596, 3570, 3572)]), 2)
    assert "buy" not in z and z["sell"]["level"] == 3626


def test_a_zone_passed_within_the_hour_is_wider_and_its_end_is_told():
    # 2026-12-30: sell 3546.21–3547.99, the hour closed at 3557.78: now it is still the zone; beyond 15 $ it is «broken» for 6 hours
    i = [view(1, 0, "UP", 3546.21, 3503.98), view(2, 1, "UP", 3580.0, 3515.19)]
    low = (3527, 3540, 3526, 3539)
    z = two(i, bars([low, (3539, 3559, 3538, 3557.78)]), 2)
    assert z["sell"]["level"] == 3546.21 and z["sell"]["far"] == 3561.21 and z["sell"]["touched"] and "broken" not in z
    up = [low, (3539, 3568, 3538, 3566)]
    z = two(i, bars(up), 2)
    assert z["sell"]["level"] == 3580.0
    assert (z["broken"]["side"], z["broken"]["level"], z["broken"]["far"]) == ("sell", 3546.21, 3561.21)
    assert "broken" in two(i, bars(up + [(3566, 3570, 3564, 3566)] * 5), 7)
    assert "broken" not in two(i, bars(up + [(3566, 3570, 3564, 3566)] * 8), 10)


def test_a_zone_left_the_way_it_was_entered_is_not_broken():
    z = two([view(1, 0, "UP", 3626, 3575)], bars([FAR, (3620, 3628, 3619, 3627), (3627, 3628, 3610, 3612)]), 3)
    assert "broken" not in z


def test_crossed_zones_never_show_together():
    i = [view(1, 0, "UP", 3626, 3575), view(2, 1, "DOWN", 3630, 3660)]
    z = two(i, bars([FAR, (3600, 3625, 3600, 3624)]), 2)
    assert not ("buy" in z and "sell" in z and z["buy"]["level"] >= z["sell"]["level"])
