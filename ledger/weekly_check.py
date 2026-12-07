"""Weekly check numbers (owner 2026-12-07), computed on every ledger run into studies/weekly_check.json so the Monday
message only has to read one small file. Report only: it changes no rule and no record.

A. BTC filter (owner: «بند بتكوين ان اظهر انه لا يفيد فأزله»): from beginner_ideas_stats.json «btc_filter».
   remove_suggested only with >= 100 filtered cases AND the blocked ideas did at least as well as the shown ones.
B. «اشترِ عند الدعم» readiness: HOURS cash ideas of beginner-ideas >= 0.5. Placed buys (WAIT_DIP) filled vs the
   mean p_reach shown; bought trades (filled WAIT_DIP + BUY_NOW ending TARGET / STOP / END): TARGET share vs mean
   p_bounce shown, net % after the owner's fees (coins 0.15 % round trip, gold 2 USD round trip).
   Ready to sell = >= 100 trades, mean net > 0 with its 95 % interval above 0, TARGET share within 8 points of p_bounce.
"""
from __future__ import annotations

import json
import math
import sys
from pathlib import Path

MIN_TRADES, GAP = 100, 0.08


def _ver(v: str) -> tuple:
    try:
        return tuple(int(x) for x in str(v).rsplit("-", 1)[-1].split("."))
    except ValueError:
        return (0,)


def _fee_pct(asset: str, entry: float) -> float:
    return 0.15 if asset != "XAU" else (2.0 / entry * 100 if entry else 0.0)


def _summary(net: list) -> dict:
    n = len(net)
    if n == 0:
        return {"n": 0}
    m = sum(net) / n
    sd = math.sqrt(sum((v - m) ** 2 for v in net) / (n - 1)) if n > 1 else 0.0
    h = 1.96 * sd / math.sqrt(n) if n > 1 else None
    return {"n": n, "mean_net_pct": round(m, 3), "ci95": None if h is None else [round(m - h, 3), round(m + h, 3)],
            "sum_net_pct": round(sum(net), 3), "wins": sum(1 for v in net if v > 0)}


def compute(root: Path) -> dict:
    st = root / "studies"
    stats = json.loads((st / "beginner_ideas_stats.json").read_text()) if (st / "beginner_ideas_stats.json").exists() else {}
    lines = [json.loads(x) for x in (st / "beginner_ideas.jsonl").read_text().splitlines() if x.strip()] \
        if (st / "beginner_ideas.jsonl").exists() else []
    bf = stats.get("btc_filter") or {}
    a = {"n": bf.get("n", 0), "shown_mean_edge_pct": bf.get("shown_mean_edge_pct"),
         "blocked_mean_edge_pct": bf.get("shadow_mean_edge_pct"), "verdict": bf.get("verdict", "INSUFFICIENT"),
         "remove_suggested": bool(bf.get("n", 0) >= 100 and bf.get("shadow_mean_edge_pct") is not None
                                  and bf["shadow_mean_edge_pct"] >= bf.get("shown_mean_edge_pct", 0))}
    idea = {e["seq"]: e["data"] for e in lines if e.get("kind") == "IDEA"}
    rows = []
    for e in lines:
        if e.get("kind") != "IDEA_RESULT":
            continue
        d = idea.get(e["data"].get("ref"))
        if not d or d.get("horizon") != "HOURS" or d.get("mode") != "cash" or _ver(d.get("version")) < (0, 5):
            continue
        rows.append((d, e["data"].get("result") or {}))

    def part(sel) -> dict:
        placed = [(d, x) for d, x in sel if d.get("kind") == "WAIT_DIP"]
        filled = [p for p in placed if p[1].get("exit") not in (None, "NOT_FILLED")]
        pr = [d["p_reach"] for d, _ in placed if isinstance(d.get("p_reach"), (int, float))]
        tr = [(d, x) for d, x in sel if d.get("kind") in ("BUY_NOW", "WAIT_DIP") and x.get("exit") in ("TARGET", "STOP", "END")
              and isinstance(x.get("idea_pct"), (int, float))]
        pb = [d["p_bounce"] for d, _ in tr if isinstance(d.get("p_bounce"), (int, float))]
        pk = [d["p_break"] for d, _ in tr if isinstance(d.get("p_break"), (int, float))]
        net = [x["idea_pct"] - _fee_pct(d.get("asset", ""), float(d.get("buy_at") or d.get("price") or 0)) for d, x in tr]
        return {"placed": len(placed), "filled": len(filled), "mean_p_reach": round(sum(pr) / len(pr), 3) if pr else None,
                "trades": len(tr),
                "target_share": round(sum(1 for _, x in tr if x["exit"] == "TARGET") / len(tr), 3) if tr else None,
                "mean_p_bounce": round(sum(pb) / len(pb), 3) if pb else None,
                "stop_share": round(sum(1 for _, x in tr if x["exit"] == "STOP") / len(tr), 3) if tr else None,
                "mean_p_break": round(sum(pk) / len(pk), 3) if pk else None, "net": _summary(net)}
    b = {"all": part(rows),
         "strong": part([r for r in rows if r[0].get("strong") is True]),
         "weak": part([r for r in rows if r[0].get("strong") is False]),
         # 0.7: the tested chances (outcome3 table) vs the old constants
         "by_bounce_source": {src: part([r for r in rows if ((r[0].get("chance_src") or {}).get("bounce") or "support-0.1") == src])
                              for src in ("outcome3", "support-0.1")},
         "by_asset": {a_: part([r for r in rows if r[0].get("asset") == a_])
                      for a_ in sorted({r[0].get("asset") for r in rows if r[0].get("asset")})}}
    t = b["all"]
    ci = t["net"].get("ci95")
    missing = []
    if t["trades"] < MIN_TRADES:
        missing.append(f"{MIN_TRADES - t['trades']} trades")
    if not (ci and ci[0] > 0):
        missing.append("mean net after fees above 0 with 95% confidence")
    if t["target_share"] is None or t["mean_p_bounce"] is None or abs(t["target_share"] - t["mean_p_bounce"]) > GAP:
        missing.append("target share within 8 points of the shown bounce chance")
    b["ready_to_sell"] = not missing
    b["missing"] = missing
    last = lines[-1]["recorded_at"] if lines else None
    return {"version": "weekly-check-0.1", "data_until": last, "btc_filter": a, "support_buy": b}


def main(argv) -> int:
    root = Path(argv[1]) if len(argv) > 1 else Path(".")
    out = compute(root)
    (root / "studies").mkdir(exist_ok=True)
    (root / "studies" / "weekly_check.json").write_text(json.dumps(out, ensure_ascii=False, indent=1) + "\n")
    print("weekly check:", out["support_buy"]["all"]["trades"], "trades, ready", out["support_buy"]["ready_to_sell"])
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
