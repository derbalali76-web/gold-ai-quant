"""studies-chain-0.1: the trade records are hash-chained; a rewrite is declared, never hidden."""
import json, sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "ledger"))
import studies_chain as C  # noqa: E402


def _w(d: Path, name: str, rows: list):
    (d / "studies").mkdir(exist_ok=True)
    with (d / "studies" / name).open("a") as f:
        for r in rows:
            f.write(json.dumps(r) + "\n")


def test_append_only_chain_verifies(tmp_path):
    _w(tmp_path, "our_trades_03.jsonl", [{"e": "OPEN", "n": 1}])
    a = C.update(tmp_path, "2026-12-20T10:00:00Z")
    assert a["prev"] == C.GENESIS and a["rewritten"] == []
    assert C.update(tmp_path, "2026-12-20T11:00:00Z") == a          # nothing new: no line added
    _w(tmp_path, "our_trades_03.jsonl", [{"e": "WIN", "n": 1}])
    b = C.update(tmp_path, "2026-12-20T12:00:00Z")
    assert b["prev"] == a["hash"] and b["files"]["our_trades_03.jsonl"]["lines"] == 2 and b["rewritten"] == []
    r = C.verify(tmp_path)
    assert r["ok"] and r["lines"] == 2 and r["changed_since_last_line"] == [] and r["rewrites_declared"] == []


def test_rewrite_is_declared(tmp_path):
    _w(tmp_path, "our_trades_03.jsonl", [{"e": "OPEN", "n": 1}, {"e": "STOP", "n": 1}])
    C.update(tmp_path, "2026-12-20T10:00:00Z")
    (tmp_path / "studies" / "our_trades_03.jsonl").write_text(json.dumps({"e": "OPEN", "n": 1}) + "\n")   # a loss removed
    assert C.verify(tmp_path)["changed_since_last_line"] == ["our_trades_03.jsonl"]
    r = C.update(tmp_path, "2026-12-20T11:00:00Z")
    assert r["rewritten"] == ["our_trades_03.jsonl"]
    v = C.verify(tmp_path)
    assert v["ok"] and v["rewrites_declared"] == [{"t": "2026-12-20T11:00:00Z", "files": ["our_trades_03.jsonl"]}]


def test_editing_an_old_chain_line_breaks_it(tmp_path):
    _w(tmp_path, "our_sells_03.jsonl", [{"e": "OPEN"}])
    C.update(tmp_path, "2026-12-20T10:00:00Z")
    _w(tmp_path, "our_sells_03.jsonl", [{"e": "WIN"}])
    C.update(tmp_path, "2026-12-20T11:00:00Z")
    p = tmp_path / "studies" / "chain.jsonl"
    ls = p.read_text().splitlines()
    ls[0] = ls[0].replace('"lines":1', '"lines":9')
    p.write_text("\n".join(ls) + "\n")
    assert not C.verify(tmp_path)["ok"]


def test_published_lists_keep_every_asset():
    import ourtrades as O
    rows = [{"asset": "XAU", "i": i} for i in range(5)] + [{"asset": "SOL", "i": i} for i in range(400)]
    out = O._last(rows)
    assert sum(1 for r in out if r["asset"] == "XAU") == 5 and sum(1 for r in out if r["asset"] == "SOL") == 300
    assert out[0] == {"asset": "SOL", "i": 399}
