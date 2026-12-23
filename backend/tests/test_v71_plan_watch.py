from goldquant import plan_watch as PW


class R:
    def __init__(self, code=200, js=None):
        self.status_code, self._js = code, js
    def json(self):
        return self._js


def plans(level=3590.0, zl=3585.0, zh=3590.0, other=3660.0, fc="DOWN", seq=7):
    return {"plans": {"XAU": {"cash": {"seq": seq, "rule": "VIEW-1.1", "forecast": fc, "level": level, "other": other,
                                       "zone_low": zl, "zone_high": zh}}}}


def test_broken_rules():
    p = plans()["plans"]["XAU"]["cash"]
    assert PW.broken(p, "XAU", 3600) is None          # above the zone: the plan stands
    assert PW.broken(p, "XAU", 3587) is None          # inside the zone: the plan is working
    assert PW.broken(p, "XAU", 3583) == "BROKEN"      # under the zone bottom
    assert PW.broken(p, "XAU", 3661) == "OTHER"       # the other level came first


def test_dispatch_once_then_wake():
    t = [1000.0]; posts = []; woke = []
    w = PW.PlanWatch(token="x", get=lambda *a, **k: R(200, plans()), post=lambda *a, **k: posts.append(1) or R(204),
                     clock=lambda: t[0])
    assert w.step({"XAU": 3600}) == {"dispatched": [], "woke": False}
    t[0] += 61
    r = w.step({"XAU": 3580}, wake=lambda: woke.append(1))
    assert r["dispatched"] == ["XAU:BROKEN"] and len(posts) == 1
    t[0] += 61
    assert w.step({"XAU": 3570})["dispatched"] == []   # same plan: not again
    t[0] += PW.WAKE_AFTER
    assert w.step({"XAU": 3570}, wake=lambda: woke.append(1))["woke"] and woke == [1]


def test_no_token_does_nothing():
    w = PW.PlanWatch(token="", get=lambda *a, **k: R(200, plans()), post=lambda *a, **k: 1 / 0)
    assert w.step({"XAU": 3500})["dispatched"] == []
