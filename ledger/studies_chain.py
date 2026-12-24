#!/usr/bin/env python3
"""studies-chain-0.1 (2026-12-20) — puts the trade records under the same hash chain and Bitcoin anchor as ledger.jsonl.

`ledger.jsonl` (forecasts) has been hash-chained and anchored since 2026-11-15. The trade records in studies/
(«صفقاتنا»: our_trades_02.jsonl, our_sells_02.jsonl, and the other event files below) were not. This adds them.

Every hour `python3 studies_chain.py update .` appends ONE line to studies/chain.jsonl:
  {"t": time, "files": {name: {"lines": n, "sha256": hash of those n lines}}, "rewritten": [...], "prev": ..., "hash": ...}
  * "hash" = SHA-256 of the line without "hash", so changing any old chain line breaks every line after it.
  * For each event file, the hash covers its first n lines. The files are append-only: a later line must still find
    the same first n lines. If a file was rewritten (its old lines changed), the new chain line says so openly in
    "rewritten" — it is never hidden, and `verify` reports it.
The daily anchor (record.sh) writes this chain's head next to ledger.jsonl's head, and OpenTimestamps stamps it.

`python3 studies_chain.py verify .` re-checks: the chain links, and that every file still starts with the lines the
LAST chain line recorded (append-only since then). Exit code 1 on a broken link. Standard library only.
"""
from __future__ import annotations

import hashlib
import json
import sys
from datetime import datetime, timezone
from pathlib import Path

VERSION = "studies-chain-1.0"   # record-1.0 (2026-12-20): a new chain for the locked record
GENESIS = "0" * 64
FILES = ("our_trades_03.jsonl", "our_sells_03.jsonl", "our_sells_04.jsonl", "our_trades_04.jsonl", "our_sells_05.jsonl", "our_trades_05.jsonl", "our_sells_06.jsonl", "forecasts.jsonl", "beginner_ideas.jsonl",
         "advice_units.jsonl", "lean_targets.jsonl", "portfolio_02.jsonl")


def _canon(d: dict) -> str:
    return json.dumps(d, sort_keys=True, separators=(",", ":"), ensure_ascii=False)


def _lines(p: Path) -> list[bytes]:
    return p.read_bytes().splitlines(keepends=True) if p.exists() else []


def _sha(ls: list[bytes]) -> str:
    h = hashlib.sha256()
    for b in ls:
        h.update(b)
    return h.hexdigest()


def _chain(root: Path) -> list[dict]:
    p = root / "studies" / "chain.jsonl"
    return [json.loads(x) for x in p.read_text().splitlines() if x.strip()] if p.exists() else []


def _seal(d: dict) -> dict:
    d = {k: v for k, v in d.items() if k != "hash"}
    return d | {"hash": hashlib.sha256(_canon(d).encode()).hexdigest()}


def update(root: Path, now: str | None = None) -> dict:
    ch = _chain(root)
    last = ch[-1] if ch else None
    files, rewritten = {}, []
    for n in FILES:
        ls = _lines(root / "studies" / n)
        files[n] = {"lines": len(ls), "sha256": _sha(ls)}
        if last and n in last["files"]:
            old = last["files"][n]
            if len(ls) < old["lines"] or _sha(ls[:old["lines"]]) != old["sha256"]:
                rewritten.append(n)
    if last and not rewritten and files == last["files"]:
        return last                                    # nothing new this hour
    row = _seal({"t": now or datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"), "version": VERSION,
                 "files": files, "rewritten": rewritten, "prev": last["hash"] if last else GENESIS})
    with (root / "studies" / "chain.jsonl").open("a") as f:
        f.write(_canon(row) + "\n")
    return row


def verify(root: Path) -> dict:
    ch = _chain(root)
    prev, problems = GENESIS, []
    for i, r in enumerate(ch):
        if r.get("prev") != prev:
            problems.append(f"line {i + 1}: prev does not match")
        if _seal(r)["hash"] != r.get("hash"):
            problems.append(f"line {i + 1}: hash does not match its content")
        prev = r.get("hash")
    rewrites = [{"t": r["t"], "files": r["rewritten"]} for r in ch if r.get("rewritten")]
    drift = []
    if ch:
        for n, v in ch[-1]["files"].items():
            ls = _lines(root / "studies" / n)
            if len(ls) < v["lines"] or _sha(ls[:v["lines"]]) != v["sha256"]:
                drift.append(n)
    return {"ok": not problems, "lines": len(ch), "head": prev, "problems": problems,
            "rewrites_declared": rewrites, "changed_since_last_line": drift}


def main(argv: list[str]) -> int:
    cmd = argv[1] if len(argv) > 1 else "verify"
    root = Path(argv[2] if len(argv) > 2 else ".")
    if cmd == "update":
        r = update(root)
        print(VERSION, "head", r["hash"][:16], "rewritten:", r["rewritten"] or "none")
        return 0
    r = verify(root)
    print(json.dumps(r, indent=1, ensure_ascii=False))
    return 0 if r["ok"] else 1


if __name__ == "__main__":
    sys.exit(main(sys.argv))
