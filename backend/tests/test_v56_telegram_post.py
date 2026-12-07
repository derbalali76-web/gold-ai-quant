"""Public Telegram channel (2026-12-07): buy ideas and their results, wins and losses, nothing chosen afterwards."""
import importlib.util
import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
spec = importlib.util.spec_from_file_location("telegram_post", ROOT / "ledger" / "telegram_post.py")
T = importlib.util.module_from_spec(spec); spec.loader.exec_module(T)


def _lines():
    base = {"horizon": "HOURS", "mode": "cash", "asset": "BTC", "price": 90000.0}
    return [
        {"seq": 1, "kind": "IDEA", "data": dict(base, kind="WAIT", buy_at=88000.0)},
        {"seq": 2, "kind": "IDEA", "data": dict(base, kind="WAIT_DIP", buy_at=89000.0, sell_at=89578.5, invalid=88500.0,
                                                p_reach=0.62, p_bounce=0.51)},
        {"seq": 3, "kind": "IDEA", "data": dict(base, mode="holder", kind="HOLD")},
        {"seq": 4, "kind": "IDEA_RESULT", "data": {"ref": 2, "result": {"exit": "STOP", "idea_pct": -0.56}}},
        {"seq": 5, "kind": "IDEA", "data": dict(base, asset="XAU", kind="BUY_NOW", price=4000.0, sell_at=4015.0, invalid=3990.0)},
        {"seq": 6, "kind": "IDEA_RESULT", "data": {"ref": 5, "result": {"exit": "TARGET", "idea_pct": 0.375}}},
    ]


def test_posts_buy_ideas_and_every_result():
    p = T.posts(_lines(), 0)
    assert [s for s, _ in p] == [2, 4, 5, 6]
    assert "89,000.00" in p[0][1] and "62%" in p[0][1] and "51%" in p[0][1]
    assert p[1][1].startswith("❌") and "−0.71%" in p[1][1]  # loss shown, after the 0.15 % fees
    assert p[3][1].startswith("✅") and "+0.33%" in p[3][1]  # gold: 2 USD on 4000
    assert T.posts(_lines(), 4) == T.posts(_lines(), 0)[2:]


def test_no_secrets_no_posts_and_first_run_starts_now(tmp_path, monkeypatch):
    (tmp_path / "studies").mkdir()
    (tmp_path / T.FILE).write_text("\n".join(json.dumps(x) for x in _lines()) + "\n")
    monkeypatch.delenv("TELEGRAM_BOT_TOKEN", raising=False)
    assert T.main(["x", str(tmp_path)]) == 0 and not (tmp_path / T.STATE).exists()
    monkeypatch.setenv("TELEGRAM_BOT_TOKEN", "t"); monkeypatch.setenv("TELEGRAM_CHAT_ID", "@c")
    sent = []
    monkeypatch.setattr(T, "send", lambda tok, chat, text: sent.append(text) or True)
    T.main(["x", str(tmp_path)])
    assert sent == [] and json.loads((tmp_path / T.STATE).read_text())["after"] == 6
