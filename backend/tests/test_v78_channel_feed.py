"""Channel market posts (owner 2026-12-24): daily note once a day from 06 UTC, a preview before a high-impact release,
an analysis after it, each written once (one Gemini call) and kept."""
from datetime import datetime, timedelta, timezone

from goldquant import channel as CH


class AI:
    enabled = True

    def __init__(self):
        self.calls = []

    def _budget(self):
        return True

    def _ask(self, prompt):
        self.calls.append(prompt)
        if "«السوق اليوم»" in prompt:
            return {"mood": "هدوء", "assets": {"XAU": "ميل للهبوط", "BTC": "تذبذب"}, "today": "لا بيانات"}, []
        if "is coming" in prompt:
            return {"what": "التضخم", "forecast": "0.2%", "previous": "0.3%", "expect": "x", "if_higher": "a",
                    "if_lower": "b"}, [{"title": "src", "url": "u"}]
        return {"actual": "0.4%", "verdict": "أعلى", "reaction": "r", "impact": "i"}, []

    def get(self, a, count=False):
        return None


def snap(a):
    bars = [[(datetime(2026, 12, 26, 10, tzinfo=timezone.utc) + timedelta(hours=h)).isoformat(), 1, 1, 1, 3600 + h]
            for h in range(6)]
    return {"price": 3610.0, "bars": {"H1": bars}}


def test_daily_pre_post_written_once():
    clock = [datetime(2026, 12, 26, 5, tzinfo=timezone.utc)]
    ev = [{"time_utc": "2026-12-26T13:30:00+00:00", "name": "CPI m/m", "importance": 3},
          {"time_utc": "2026-12-26T14:00:00+00:00", "name": "Small", "importance": 1}]
    ai = AI()
    c = CH.Channel(ai, snap, lambda: ev, clock=lambda: clock[0])
    assert c.feed()["items"] == []                                   # before 06 UTC, no event close
    clock[0] = datetime(2026, 12, 26, 12, 30, tzinfo=timezone.utc)
    items = c.feed()["items"]
    assert [i["kind"] for i in items] == ["daily", "pre"] and items[0]["assets"]["XAU"]["price"] == 3610.0
    assert items[1]["forecast"] == "0.2%" and len(ai.calls) == 2
    c.feed(); assert len(ai.calls) == 2                               # kept, not written again
    clock[0] = datetime(2026, 12, 26, 14, 0, tzinfo=timezone.utc)
    items = c.feed()["items"]
    post = [i for i in items if i["kind"] == "post"][0]
    assert post["actual"] == "0.4%" and post["gold_move"]["price_before"] == 3602.0 and len(ai.calls) == 3
