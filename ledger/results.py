"""The public results page's data (owner 2026-12-10 «نعم», suggestion 4): studies/results_page.json.

From the record itself, every run: for each frame, how many of the scored forecasts («⬆ نحو X» / «⬇ إلى X», the
cash side, VIEW-1.1) reached their level first (right), the other level first (wrong) or neither in their window
(counted as not right); the latest scored ones; and the running ones. Nothing here is estimated.
usage: python3 results.py REPO_DIR
"""
from __future__ import annotations

import json
import sys
from datetime import datetime, timezone
from pathlib import Path

FILE = "studies/beginner_ideas.jsonl"
OUT = "studies/results_page.json"
VIEW = "VIEW-1.1"


def build(lines: list, now: datetime) -> dict:
    ideas = {e["seq"]: e for e in lines if e.get("kind") == "IDEA"}
    frames = {h: {"right": 0, "wrong": 0, "neither": 0} for h in ("HOURS", "WEEK", "MONTH")}
    latest, scored = [], set()
    for e in lines:
        if e.get("kind") != "IDEA_RESULT":
            continue
        d = e["data"]
        i = ideas.get(d.get("ref"))
        if not i or i["data"].get("rule") != VIEW or d.get("mode") != "cash" or not i["data"].get("forecast"):
            continue
        scored.add(d["ref"])
        fc = (d.get("result") or {}).get("forecast")
        h = d.get("horizon")
        if h not in frames or fc is None:
            continue
        k = "right" if fc == "TARGET" else "wrong" if fc == "STOP" else "neither"
        frames[h][k] += 1
        latest.append({"asset": d["asset"], "horizon": h, "forecast": i["data"]["forecast"],
                       "level": i["data"].get("level"), "at": i.get("recorded_at"), "outcome": k})
    for f in frames.values():
        n = f["right"] + f["wrong"] + f["neither"]
        f["n"] = n
        f["pct"] = round(100 * f["right"] / n) if n else None
    running = {}
    for s, e in ideas.items():
        d = e["data"]
        if d.get("rule") != VIEW or d.get("mode") != "cash":
            continue
        try:
            exp = datetime.fromisoformat(d["expires"].replace("Z", "+00:00"))
        except (KeyError, ValueError):
            continue
        if exp <= now:
            continue
        running[(d["asset"], d["horizon"])] = None if (not d.get("forecast") or s in scored) else {"asset": d["asset"], "horizon": d["horizon"], "forecast": d["forecast"],
                                               "level": d.get("level"), "at": e.get("recorded_at"), "ends": d["expires"]}
    return {"version": "results-page-0.1", "at": now.strftime("%Y-%m-%dT%H:%M:%SZ"), "frames": frames,
            "latest": latest[-10:][::-1], "running": sorted((r for r in running.values() if r), key=lambda r: r["ends"])[:10]}


def main(repo: str = ".") -> dict:
    p = Path(repo) / FILE
    lines = [json.loads(x) for x in p.read_text(encoding="utf-8").splitlines() if x.strip()] if p.exists() else []
    out = build(lines, datetime.now(timezone.utc))
    (Path(repo) / OUT).write_text(json.dumps(out, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
    return out


if __name__ == "__main__":
    print(json.dumps(main(sys.argv[1] if len(sys.argv) > 1 else ".")["frames"]))
