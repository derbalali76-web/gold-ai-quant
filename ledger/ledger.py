#!/usr/bin/env python3
"""AI QUANT public trust ledger — standard library only, so anyone can read and re-run it.

Every hour a workflow fetches the app server's public snapshot and runs `python ledger.py update snapshot.json`:
  * a validated recommendation (REC) is appended the moment it is published — BEFORE its outcome exists;
  * the day's analysis (BRIEF: bias UP/DOWN/SIDEWAYS) is appended once per day, before that day closes;
  * when the price later reaches the stop, the target, or the time limit, a RESULT line is appended.
Lines are never edited or deleted. Each line carries the SHA-256 of the previous one, so changing any old line
breaks every hash after it, and every line is in a git commit whose time GitHub records.

`python ledger.py verify` re-checks the whole chain and recomputes stats.json from the lines alone.

Rules (deliberately conservative):
  * MARKET entry = the snapshot price at the recording time; LIMIT entry fills only if a later bar trades into the
    entry zone before the plan expires (otherwise NOT_FILLED, excluded from wins and losses).
  * Only bars that OPEN after the recording time are used (no look-ahead into the current bar).
  * If one bar touches both the stop and the target, the STOP is counted.
  * Results are in R (multiples of the initial risk) after the published cost per ounce.
  * Baseline: the same entry/stop/target distances, always taken as a BUY — does choosing the direction add value
    over gold's long-term upward drift?
  * BRIEF is scored at that day's close: UP correct if close > recorded price, DOWN correct if close < it.
    SIDEWAYS/UNKNOWN are not scored. Baseline: "always UP" on the same days.
"""
from __future__ import annotations

import hashlib
import json
import math
import sys
from datetime import datetime, timedelta, timezone
from pathlib import Path
from typing import Optional
from zoneinfo import ZoneInfo

sys.path.insert(0, str(Path(__file__).resolve().parent))
import advice as ADV  # noqa: E402  advice-0.1.0 (pre-registered 2026-11-17)

NY = ZoneInfo("America/New_York")

GENESIS = "0" * 64
TF_MIN = {"H1": 60, "D1": 1440}
KEEP = {"H1": 3000, "D1": 600}
DEFAULT_LIFE = {"HOURS": timedelta(hours=8), "WEEK": timedelta(days=7), "MONTH": timedelta(days=31)}
RES_TF = {"HOURS": "H1", "WEEK": "D1", "MONTH": "D1"}
HILO_CASES = {"BTC": ("4h", "24h"), "ETH": ("4h", "24h")}  # live validation of the high / low bounds engine
RANGE_FRESH = timedelta(minutes=75)  # a range is recorded only within this time of its issue (the hourly run)
RANGE_CADENCE = {"4h": lambda t: t.hour % 4 == 0, "24h": lambda t: t.hour == 0,
                 "1w": lambda t: t.weekday() == 0 and t.hour == 0}
CROSS_TOL = 0.002  # two independent computations of the same issue agree within 0.2 % (parameters of the same week)
MAX_SNAPSHOT_AGE = timedelta(minutes=20)  # rule 2 (2026-11-15); was 2 h: entry must be tradable at recording


# ---------------------------------------------------------------- helpers
def ts(s: str) -> datetime:
    d = datetime.fromisoformat(s.replace("Z", "+00:00"))
    return d if d.tzinfo else d.replace(tzinfo=timezone.utc)


def iso(d: datetime) -> str:
    return d.astimezone(timezone.utc).isoformat(timespec="seconds").replace("+00:00", "Z")


def weekend(t: datetime) -> bool:
    """Bar opening inside the weekly close (Fri 17:00 -> Sun 18:00 New York time, DST-aware): some feeds print flat
    weekend quotes that are not market prices."""
    n = t.astimezone(NY)
    d, h = n.weekday(), n.hour
    return d == 5 or (d == 4 and h >= 17) or (d == 6 and h < 18)


ASSETS = ("XAU", "BTC", "ETH", "SOL", "XRP", "BNB", "DOGE")  # XRP / BNB / DOGE from 2026-12-04
NEW_ASSETS = ("XRP", "BNB", "DOGE")  # their expected issue times start at their first recorded range


def asset_of(e: dict) -> str:
    return e["data"].get("asset") or "XAU"  # lines written before multi-asset support are gold


def canon(obj) -> str:
    return json.dumps(obj, sort_keys=True, separators=(",", ":"), ensure_ascii=False)


def line_hash(e: dict) -> str:
    body = {k: e[k] for k in ("seq", "recorded_at", "kind", "data", "prev")}
    return hashlib.sha256(canon(body).encode("utf-8")).hexdigest()


class Ledger:
    def __init__(self, root: Path):
        self.root = Path(root)
        self.path = self.root / "ledger.jsonl"
        self.entries: list[dict] = []
        if self.path.exists():
            for raw in self.path.read_text(encoding="utf-8").splitlines():
                if raw.strip():
                    self.entries.append(json.loads(raw))
        self.checks: list[dict] = []  # cross-checks of this run (ledger-action vs server), not part of the chain
        self.bars = {}  # (asset, tf) -> {iso: row}
        for a in ASSETS:
            for tf in TF_MIN:
                self.bars[(a, tf)] = self._load_bars(a, tf)

    # -------- storage
    def _bars_path(self, asset, tf):
        return self.root / (f"bars_{tf}.json" if asset == "XAU" else f"bars_{asset}_{tf}.json")

    def _load_bars(self, asset, tf) -> dict:
        p = self._bars_path(asset, tf)
        rows = json.loads(p.read_text(encoding="utf-8")) if p.exists() else []
        return {r[0]: r for r in rows if not (asset == "XAU" and weekend(ts(r[0])))}

    def head(self) -> str:
        return self.entries[-1]["hash"] if self.entries else GENESIS

    def append(self, kind: str, data: dict, now: datetime) -> dict:
        e = {"seq": len(self.entries) + 1, "recorded_at": iso(now), "kind": kind, "data": data, "prev": self.head()}
        e["hash"] = line_hash(e)
        self.entries.append(e)
        with self.path.open("a", encoding="utf-8") as f:
            f.write(canon(e) + "\n")
        return e

    def save_bars(self):
        for (a, tf), rows in self.bars.items():
            if not rows and not self._bars_path(a, tf).exists():
                continue
            keep = [rows[k] for k in sorted(rows)][-KEEP[tf]:]
            self.bars[(a, tf)] = {r[0]: r for r in keep}
            self._bars_path(a, tf).write_text(json.dumps(keep, separators=(",", ":")), encoding="utf-8")

    # -------- verification
    def verify(self) -> list[str]:
        errs, prev, recs = [], GENESIS, {}
        for i, e in enumerate(self.entries, 1):
            if e.get("seq") != i:
                errs.append(f"line {i}: seq {e.get('seq')} != {i}")
            if e.get("prev") != prev:
                errs.append(f"line {i}: prev hash does not match line {i - 1}")
            if line_hash(e) != e.get("hash"):
                errs.append(f"line {i}: content does not match its hash (edited?)")
            if e["kind"] in ("REC", "BRIEF", "RANGE", "HILO"):
                recs[e["seq"]] = e
            elif e["kind"] == "SCENARIO":
                ref = recs.get(e["data"].get("ref"))
                if ref is None or ref["kind"] != "BRIEF":
                    errs.append(f"line {i}: scenario for unknown forecast {e['data'].get('ref')}")
                elif e["recorded_at"] != ref["recorded_at"]:
                    errs.append(f"line {i}: scenario not registered together with its forecast")
                recs[e["seq"]] = e
            elif e["kind"] in ("RESULT", "BRIEF_RESULT", "SCENARIO_RESULT", "RANGE_RESULT", "HILO_RESULT"):
                ref = recs.get(e["data"].get("ref"))
                if ref is None:
                    errs.append(f"line {i}: result for unknown line {e['data'].get('ref')}")
                elif ts(e["recorded_at"]) < ts(ref["recorded_at"]):
                    errs.append(f"line {i}: result recorded before its recommendation")
            prev = e.get("hash")
        return errs

    # -------- queries
    def open_items(self, kind: str) -> list[dict]:
        done = {e["data"]["ref"] for e in self.entries
                if e["kind"] in ("RESULT", "BRIEF_RESULT", "SCENARIO_RESULT", "RANGE_RESULT", "HILO_RESULT",
                                 "ADVICE_RESULT")}
        return [e for e in self.entries if e["kind"] == kind and e["seq"] not in done]

    def sorted_bars(self, tf: str, asset: str = "XAU") -> list[tuple[datetime, float, float, float, float]]:
        return [(ts(r[0]), *map(float, r[1:5])) for _, r in sorted(self.bars[(asset, tf)].items())]

    # -------- update
    def ingest(self, snap: dict, now: datetime) -> list[dict]:
        """Merge closed bars, record new RECs / BRIEF, then resolve what can be resolved. Returns new lines."""
        before = len(self.entries)
        asset = snap.get("asset") or "XAU"
        if asset not in ASSETS:
            return []
        as_of = ts(snap["as_of"])
        for tf in TF_MIN:
            step = timedelta(minutes=TF_MIN[tf])
            for r in (snap.get("bars") or {}).get(tf, []):
                t = ts(r[0])
                o, h, l, c = map(float, r[1:5])
                if t + step <= min(as_of, now) and not (asset == "XAU" and weekend(t)) and l <= min(o, c) \
                        and h >= max(o, c) and l > 0:
                    self.bars[(asset, tf)][iso(t)] = [iso(t), o, h, l, c]
        fresh = timedelta(0) <= now - as_of <= MAX_SNAPSHOT_AGE and snap.get("price") is not None
        if fresh:
            self._record_recs(snap, now, asset)
            self._record_brief(snap, now, asset)
            self._record_advice(snap, now, asset)
        self._record_ranges(snap, now, asset)
        self._record_hilo(snap, now, asset)
        self._resolve(now)
        self.save_bars()
        return self.entries[before:]

    def _record_recs(self, snap, now, asset="XAU"):
        open_h = {e["data"]["horizon"] for e in self.open_items("REC") if asset_of(e) == asset}
        for r in snap.get("recommendations") or []:
            hz, side = r.get("horizon"), r.get("side")
            stop, target = r.get("stop"), r.get("target")
            if hz not in DEFAULT_LIFE or side not in ("BUY", "SELL") or hz in open_h or not stop or not target:
                continue
            price = float(snap["price"])
            expires = ts(r["valid_until"]) if r.get("valid_until") else now + DEFAULT_LIFE[hz]
            expires = min(max(expires, now + timedelta(hours=1)), now + DEFAULT_LIFE[hz] * 2)
            d = 1 if side == "BUY" else -1
            if (target - price) * d <= 0 or (price - stop) * d <= 0:
                if r.get("order", "MARKET") == "MARKET":
                    continue  # already past the stop or the target: not a valid market entry
            self.append("REC", {
                "fid": forecast_id(asset, "REC", hz, snap["as_of"], r.get("model_version") or snap.get("model_version")),
                "asset": asset, "horizon": hz, "side": side, "order": r.get("order") or "MARKET",
                "price_at_record": price, "entry_low": r.get("entry_low"), "entry_high": r.get("entry_high"),
                "stop": float(stop), "target": float(target), "expires": iso(expires),
                "cost": float(snap.get("cost") or 0.0), "method": r.get("method"),
                "model_version": r.get("model_version") or snap.get("model_version"),
                "symbol": snap.get("symbol", "XAUUSD"), "source_as_of": snap["as_of"]}, now)
            open_h.add(hz)

    def _record_brief(self, snap, now, asset="XAU"):
        b = snap.get("brief")
        if not b or snap.get("market_closed") or b.get("bias") not in ("UP", "DOWN", "SIDEWAYS", "UNKNOWN"):
            return
        day = b.get("date")
        if day != now.date().isoformat():
            return  # only today's brief, recorded before today's close (no look-ahead)
        if any(e["kind"] == "BRIEF" and e["data"]["date"] == day and asset_of(e) == asset for e in self.entries):
            return
        fid = forecast_id(asset, "BRIEF", day, snap["as_of"], snap.get("model_version"))
        br = self.append("BRIEF", {"fid": fid, "asset": asset, "date": day, "bias": b["bias"],
                                   "price_at_record": float(snap["price"]), "scenarios": b.get("scenarios") or [],
                                   "model_version": snap.get("model_version"), "source_as_of": snap["as_of"],
                                   **({"outcome3": b["outcome3"]} if b.get("outcome3") else {})}, now)
        # strategy layer: CASH / HOLDING scenarios registered in the SAME run as the forecast, before any outcome
        for sc in build_scenarios(br, float(snap.get("cost") or 0.0), now):
            self.append("SCENARIO", sc, now)

    def _record_advice(self, snap, now, asset="XAU"):
        """advice-0.1.0: the app's «ماذا أفعل؟» for a holder and for cash, once per asset per UTC day."""
        if snap.get("market_closed") or snap.get("mode", "LIVE") != "LIVE":
            return
        day = now.date().isoformat()
        if any(e["kind"] == "ADVICE" and e["data"]["date"] == day and asset_of(e) == asset for e in self.entries):
            return
        a = ADV.record(snap)
        if a is None:
            return
        self.append("ADVICE", {"fid": forecast_id(asset, "ADVICE", day, snap["as_of"], ADV.VERSION), "asset": asset,
                               "date": day, "price_at_record": float(snap["price"]),
                               "cost": float(snap.get("cost") or 0.0), "source_as_of": snap["as_of"],
                               "expires": iso(now + ADV.WINDOW), **a}, now)

    def _resolve_advice(self, now):
        for e in self.open_items("ADVICE"):
            d, rec = e["data"], ts(e["recorded_at"])
            exp, step = ts(d["expires"]), timedelta(hours=1)
            bars = self.sorted_bars("H1", asset_of(e))
            later = [b for b in bars if b[0] >= rec and b[0] + step <= now]
            if not (now >= exp + step or (later and later[-1][0] >= exp)):
                continue
            window = [b for b in later if b[0] < exp]
            if not window:
                self.append("ADVICE_RESULT", {"ref": e["seq"], "outcome": "NO_DATA"}, now)
                continue
            out = ADV.score(d, d["price_at_record"], d["cost"], window)
            self.append("ADVICE_RESULT", {"ref": e["seq"], "outcome": "SCORED", **out}, now)

    def _record_ranges(self, snap, now, asset="XAU"):
        """Price-range engine (experimental): one 80 % close interval per horizon on a fixed cadence, recorded within
        RANGE_FRESH of its issue time (before any outcome) with its bounds and model version."""
        have = {(asset_of(e), e["data"]["horizon"], e["data"]["issued_at"]) for e in self.entries if e["kind"] == "RANGE"}
        for r in snap.get("ranges") or []:
            h, issued = r.get("horizon"), r.get("issued_at")
            if h not in RANGE_CADENCE or not issued or r.get("low") is None or r.get("high") is None:
                continue
            t = ts(issued)
            if (asset, h, iso(t)) in have:
                self._crosscheck("RANGE", asset, h, iso(t), snap, r, ("low", "high"))
                continue
            if not (timedelta(0) <= now - t <= RANGE_FRESH) or not RANGE_CADENCE[h](t):
                continue
            if not float(r["low"]) < float(r["close_at_issue"]) < float(r["high"]):
                continue
            self.append("RANGE", dict({"fid": forecast_id(asset, "RANGE", h, iso(t), r.get("version")), "asset": asset,
                                       "horizon": h, "bars": int(r["bars"]), "issued_at": iso(t),
                                       "close_at_issue": float(r["close_at_issue"]), "low": float(r["low"]),
                                       "high": float(r["high"]), "version": r.get("version"),
                                       "qualified": bool(r.get("qualified")), "experimental": True},
                                      **provenance(snap, r)), now)

    def _record_hilo(self, snap, now, asset="XAU"):
        """High / low bounds, live validation (pre-registered in backend goldquant/hilo.py LIVE_PREREG): BTC / ETH,
        4 h and 24 h, issued every 4 h; model and both baselines recorded together before any outcome."""
        if asset not in HILO_CASES:
            return
        have = {(asset_of(e), e["data"]["horizon"], e["data"]["issued_at"]) for e in self.entries if e["kind"] == "HILO"}
        for r in snap.get("hilo") or []:
            h, issued = r.get("horizon"), r.get("issued_at")
            if h not in HILO_CASES[asset] or not issued:
                continue
            t = ts(issued)
            if (asset, h, iso(t)) in have:
                self._crosscheck("HILO", asset, h, iso(t), snap, r, ("m_lower", "m_upper", "b2_lower", "b2_upper"))
                continue
            if not (timedelta(0) <= now - t <= RANGE_FRESH) or t.hour % 4:
                continue
            c = float(r["close_at_issue"])
            keys = [f"{k}_{s}" for k in ("m", "b1", "b2") for s in ("lower", "upper")]
            if any(r.get(k) is None for k in keys) or not all(float(r[f"{k}_lower"]) < c < float(r[f"{k}_upper"])
                                                                for k in ("m", "b1", "b2")):
                continue
            self.append("HILO", dict({"fid": forecast_id(asset, "HILO", h, iso(t), r.get("version")), "asset": asset,
                                      "horizon": h, "bars": int(r["bars"]), "issued_at": iso(t),
                                      "expires_at": iso(t + timedelta(hours=int(r["bars"]))), "close_at_issue": c,
                                      "version": r.get("version"), "experimental": True},
                                     **{k: float(r[k]) for k in keys}, **provenance(snap, r)), now)

    def _crosscheck(self, kind, asset, h, issued, snap, r, keys):
        """The same issue already recorded from the other source: compare (never overwrite). Kept for the monitor."""
        e = next((x for x in reversed(self.entries) if x["kind"] == kind and asset_of(x) == asset
                  and x["data"]["horizon"] == h and x["data"]["issued_at"] == issued), None)
        src = snap.get("source") or "server"
        if e is None or e["data"].get("source", "server") == src:
            return
        try:
            diff = max(abs(float(r[k]) / float(e["data"][k]) - 1) for k in keys)
        except (KeyError, TypeError, ValueError, ZeroDivisionError):
            return
        self.checks.append({"kind": kind, "asset": asset, "horizon": h, "issued_at": issued, "recorded": e["data"].get(
            "source", "server"), "other": src, "max_rel_diff": round(diff, 8), "agree": diff <= CROSS_TOL})

    def _resolve_hilo(self, now):
        for e in self.open_items("HILO"):
            d, a = e["data"], asset_of(e)
            bars = self.sorted_bars("H1", a)
            issue_open = ts(d["issued_at"]) - timedelta(hours=1)
            idx = next((i for i, b in enumerate(bars) if b[0] == issue_open), None)
            if idx is not None and len(bars) > idx + d["bars"]:
                win = bars[idx + 1: idx + 1 + d["bars"]]
                if win[-1][0] != issue_open + timedelta(hours=d["bars"]):  # a gap inside the window: cannot score
                    self.append("HILO_RESULT", {"ref": e["seq"], "outcome": "NO_DATA", "reason": "gap"}, now)
                    continue
                hi, lo, c0 = max(b[2] for b in win), min(b[3] for b in win), d["close_at_issue"]
                out = {"ref": e["seq"], "outcome": "SCORED", "high": hi, "low": lo}
                U, D = 100 * math.log(hi / c0), 100 * math.log(lo / c0)
                for k in ("m", "b1", "b2"):
                    u, l = 100 * math.log(d[f"{k}_upper"] / c0), 100 * math.log(d[f"{k}_lower"] / c0)
                    out[k] = {"upper_exceeded": hi > d[f"{k}_upper"], "lower_exceeded": lo < d[f"{k}_lower"],
                              "inside": hi <= d[f"{k}_upper"] and lo >= d[f"{k}_lower"],
                              "pinball_up": round(max(0.9 * (U - u), -0.1 * (U - u)), 6),
                              "pinball_down": round(max(0.1 * (D - l), -0.9 * (D - l)), 6),
                              "path_score": round((u - l) + 10 * (max(U - u, 0) + max(l - D, 0)), 6)}
                self.append("HILO_RESULT", out, now)
            elif now - ts(d["issued_at"]) > timedelta(days=12):
                self.append("HILO_RESULT", {"ref": e["seq"], "outcome": "NO_DATA"}, now)

    def _resolve_ranges(self, now):
        for e in self.open_items("RANGE"):
            d, a = e["data"], asset_of(e)
            bars = self.sorted_bars("H1", a)
            issue_open = ts(d["issued_at"]) - timedelta(hours=1)
            idx = next((i for i, b in enumerate(bars) if b[0] == issue_open), None)
            if idx is not None and len(bars) > idx + d["bars"]:
                tb = bars[idx + d["bars"]]
                c = tb[4]
                self.append("RANGE_RESULT", {"ref": e["seq"], "outcome": "INSIDE" if d["low"] <= c <= d["high"] else
                                             ("ABOVE" if c > d["high"] else "BELOW"), "close": c,
                                             "target_bar": iso(tb[0])}, now)
            elif now - ts(d["issued_at"]) > timedelta(days=12):
                self.append("RANGE_RESULT", {"ref": e["seq"], "outcome": "NO_DATA"}, now)

    def _resolve(self, now):
        self._resolve_advice(now)
        self._resolve_ranges(now)
        self._resolve_hilo(now)
        for e in self.open_items("SCENARIO"):
            out = simulate_scenario(e["data"], ts(e["recorded_at"]), self.sorted_bars("H1", e["data"]["asset"]), now)
            if out is not None:
                out["ref"] = e["seq"]
                self.append("SCENARIO_RESULT", out, now)
        for e in self.open_items("REC"):
            a = asset_of(e)
            out = simulate(e["data"], ts(e["recorded_at"]), self.sorted_bars(RES_TF[e["data"]["horizon"]], a), now)
            if out is None:
                continue
            base = simulate(baseline_of(e["data"]), ts(e["recorded_at"]),
                            self.sorted_bars(RES_TF[e["data"]["horizon"]], a), now)
            out["ref"] = e["seq"]
            out["baseline_r"] = None if base is None else base.get("r")
            self.append("RESULT", out, now)
        d1s = {a: {b[0].date().isoformat(): b for b in self.sorted_bars("D1", a)} for a in ASSETS}
        for e in self.open_items("BRIEF"):
            bar = d1s[asset_of(e)].get(e["data"]["date"])
            if bar is None:
                if now - ts(e["recorded_at"]) > timedelta(days=5):
                    self.append("BRIEF_RESULT", {"ref": e["seq"], "outcome": "NO_DATA"}, now)
                continue
            close, p, bias = bar[4], e["data"]["price_at_record"], e["data"]["bias"]
            if bias in ("UP", "DOWN"):
                ok = close > p if bias == "UP" else close < p
                outcome = "CORRECT" if ok else "WRONG"
            else:
                outcome = "NOT_SCORED"
            self.append("BRIEF_RESULT", {"ref": e["seq"], "outcome": outcome, "close": close,
                                         "baseline_up_correct": close > p}, now)


def provenance(snap: dict, r: dict) -> dict:
    """Who computed an issue (the ledger workflow itself or the app server) and from which published parameters."""
    out = {"source": snap.get("source") or "server"}
    for k in ("params_sha", "trained_until"):
        if r.get(k):
            out[k] = str(r[k])
    return out


def forecast_id(asset: str, kind: str, key: str, source_as_of: str, model: Optional[str]) -> str:
    """One stable id per official forecast (old lines without it are identified by their sequence number)."""
    return hashlib.sha256(f"{asset}|{kind}|{key}|{source_as_of}|{model}".encode()).hexdigest()[:16]


def fid_of(e: dict) -> str:
    return e["data"].get("fid") or f"seq{e['seq']}"


# ---------------------------------------------------------------- strategy scenarios (experimental, NOT recommendations)
# Fixed hypothetical execution rules, registered with each daily forecast, evaluated on H1 bars that open after
# the registration time, with the asset's published round-trip cost (spread + slippage + fees) per in/out pair.
STRATEGIES = {
    "CASH_BUY_DIP": "CASH",     # limit buy at S1, target R1, stop S2, else exit at expiry close
    "CASH_WAIT_LOWER": "CASH",  # wait to buy at S2 instead of buying now (compared with buying now)
    "HOLD_SELL_REBUY": "HOLD",  # sell on an H1 close below S1, buy back at S2, else forced buy-back at expiry
}
SCENARIO_LIFE = timedelta(hours=24)


def _levels(brief: dict):
    s1 = s2 = r1 = None
    for sc in brief.get("scenarios") or []:
        if sc.get("kind") == "BEAR":
            s1, s2 = sc.get("trigger"), sc.get("target")
        elif sc.get("kind") == "BULL":
            r1 = sc.get("trigger")
    return s1, s2, r1


def build_scenarios(brief_line: dict, cost: float, now: datetime) -> list[dict]:
    b = brief_line["data"]
    s1, s2, r1 = _levels(b)
    p0 = b["price_at_record"]
    if s1 is None or s2 is None or r1 is None or not (s2 < s1 < p0 < r1):
        return []  # levels must bracket the price; otherwise no scenario is registered (and none is invented later)
    exp = now + SCENARIO_LIFE
    if b.get("asset", "XAU") == "XAU":  # gold: 24 TRADING hours (the weekly close does not count)
        exp, open_h = now, 0
        while open_h < 24:
            exp += timedelta(hours=1)
            open_h += 0 if weekend(exp) else 1
    out = []
    for name, pos in STRATEGIES.items():
        out.append({"sid": f"{fid_of(brief_line)}:{name}", "fid": fid_of(brief_line), "ref": brief_line["seq"],
                    "asset": b.get("asset", "XAU"), "position": pos, "strategy": name, "bias": b["bias"],
                    "price_at_record": p0, "s1": s1, "s2": s2, "r1": r1, "cost": cost, "expires": iso(exp),
                    "model_version": b.get("model_version"), "experimental": True})
    return out


def simulate_scenario(sc: dict, recorded: datetime, bars: list, now: datetime) -> Optional[dict]:
    """None while undecided. Every scenario ends as TRIGGERED (with its result) or NOT_TRIGGERED."""
    exp, step = ts(sc["expires"]), timedelta(hours=1)
    later = [b for b in bars if b[0] >= recorded and b[0] + step <= now]
    window = [b for b in later if b[0] < exp]
    done = now >= exp + step or (later and later[-1][0] >= exp)
    if not done:
        return None
    if not window:
        return {"outcome": "NO_DATA"}
    p0, s1, s2, r1, cost = sc["price_at_record"], sc["s1"], sc["s2"], sc["r1"], sc["cost"]
    close_exp = window[-1][4]
    buy_now = (close_exp - p0 - cost) / p0 * 100  # reference for CASH: buy at the registration price, hold to expiry
    st = sc["strategy"]
    if st == "CASH_BUY_DIP":
        fill_i = next((i for i, b in enumerate(window) if b[3] <= s1), None)
        if fill_i is None:
            return {"outcome": "NOT_TRIGGERED", "return_pct": 0.0, "ref_buy_now_pct": round(buy_now, 4),
                    "ref_cash_pct": 0.0, "beat_ref": 0.0 > buy_now}
        entry = min(s1, window[fill_i][1])
        risk = entry - s2
        exit_, how = close_exp, "EXPIRY"
        for b in window[fill_i:]:
            if b[3] <= s2:  # stop first when both are touched in one bar
                exit_, how = min(s2, b[1]) if b is not window[fill_i] else s2, "STOP"
                break
            if b[2] >= r1:
                exit_, how = r1, "TARGET"
                break
        ret = (exit_ - entry - cost) / p0 * 100
        return {"outcome": "TRIGGERED", "exit": how, "entry": round(entry, 4), "exit_price": round(exit_, 4),
                "r": round((exit_ - entry - cost) / risk, 3) if risk > 0 else None, "return_pct": round(ret, 4),
                "ref_buy_now_pct": round(buy_now, 4), "ref_cash_pct": 0.0, "beat_ref": ret > buy_now,
                "win": ret > 0}
    if st == "CASH_WAIT_LOWER":
        fill = next((min(s2, b[1]) for b in window if b[3] <= s2), None)
        if fill is None:  # never reached S2: waiting cost (or saved) the move from p0 to the expiry close
            adv = (p0 - close_exp) / p0 * 100
            return {"outcome": "NOT_TRIGGERED", "advantage_pct": round(adv, 4), "return_pct": round(adv, 4),
                    "beat_ref": adv > 0}
        adv = (p0 - fill) / p0 * 100  # bought cheaper than buying at registration (same cost in both cases)
        return {"outcome": "TRIGGERED", "fill": round(fill, 4), "advantage_pct": round(adv, 4),
                "return_pct": round(adv, 4), "beat_ref": adv > 0, "win": adv > 0}
    if st == "HOLD_SELL_REBUY":
        sell_i = next((i for i, b in enumerate(window) if b[4] < s1), None)
        if sell_i is None:  # S1 never broken: the holder just held — not a success, not a failure
            return {"outcome": "NOT_TRIGGERED", "return_pct": 0.0, "ref_hold_pct": 0.0, "beat_ref": False}
        sell = window[sell_i][4]
        rebuy, how = close_exp, "FORCED_AT_EXPIRY"
        for b in window[sell_i + 1:]:
            if b[3] <= s2:
                rebuy, how = min(s2, b[1]), "AT_S2"
                break
        ret = (sell - rebuy - cost) / p0 * 100  # vs simply holding; a falling price alone is NOT a success
        return {"outcome": "TRIGGERED", "sell": round(sell, 4), "rebuy": round(rebuy, 4), "rebuy_how": how,
                "return_pct": round(ret, 4), "ref_hold_pct": 0.0, "beat_ref": ret > 0, "win": ret > 0}
    return {"outcome": "UNKNOWN_STRATEGY"}


def scenario_stats(entries: list[dict]) -> dict:
    """Experimental strategy layer, separated by asset / strategy / horizon (daily brief) / model version."""
    scen = {e["seq"]: e for e in entries if e["kind"] == "SCENARIO"}
    out: dict = {}
    for e in entries:
        if e["kind"] != "SCENARIO_RESULT" or e["data"]["ref"] not in scen:
            continue
        sc = scen[e["data"]["ref"]]["data"]
        for key in ("all", f"model:{sc.get('model_version')}", f"bias:{sc.get('bias')}"):
            out.setdefault(sc["asset"], {}).setdefault(sc["strategy"], {}).setdefault(key, []).append(e["data"])

    def block(rows):
        trig = [r for r in rows if r.get("outcome") == "TRIGGERED"]
        rets = [r.get("return_pct", 0.0) for r in rows if r.get("outcome") in ("TRIGGERED", "NOT_TRIGGERED")]
        rs = [r["r"] for r in trig if r.get("r") is not None]
        eq = peak = dd = 0.0
        for v in rets:
            eq += v
            peak = max(peak, eq)
            dd = max(dd, peak - eq)
        beat = [r for r in rows if r.get("outcome") in ("TRIGGERED", "NOT_TRIGGERED")]
        return {"scenarios": len(rows), "triggered": len(trig),
                "not_triggered": sum(1 for r in rows if r.get("outcome") == "NOT_TRIGGERED"),
                "wins": sum(1 for r in trig if r.get("win")), "losses": sum(1 for r in trig if not r.get("win")),
                "avg_r": round(sum(rs) / len(rs), 3) if rs else None,
                "avg_return_pct": round(sum(rets) / len(rets), 4) if rets else None,
                "total_return_pct": round(sum(rets), 4) if rets else None,
                "max_drawdown_pct": round(dd, 4) if rets else None,
                "beat_reference_share": round(sum(1 for r in beat if r.get("beat_ref")) / len(beat), 4) if beat else None}
    return {"experimental": True,
            "note": "Hypothetical scenarios with fixed rules, registered before outcomes. NOT validated recommendations.",
            "assets": {a: {st: {k: block(v) for k, v in g.items()} for st, g in sts.items()} for a, sts in out.items()}}


def baseline_of(r: dict) -> dict:
    """The same distances, always as a BUY."""
    if r["side"] == "BUY":
        return dict(r)
    p = r["price_at_record"]
    lo, hi = r.get("entry_low"), r.get("entry_high")
    return dict(r, side="BUY", stop=2 * p - r["stop"], target=2 * p - r["target"],
                entry_low=None if hi is None else 2 * p - hi, entry_high=None if lo is None else 2 * p - lo)


def simulate(r: dict, recorded: datetime, bars: list, now: datetime) -> dict | None:
    """Outcome of a recorded plan on bars that open after `recorded`. None while still undecided."""
    d = 1 if r["side"] == "BUY" else -1
    expires = ts(r["expires"])
    step = timedelta(minutes=TF_MIN["H1" if r["horizon"] == "HOURS" else "D1"])
    later = [b for b in bars if b[0] >= recorded and b[0] + step <= now]
    entry, i0 = None, 0
    if r["order"] == "MARKET":
        entry = r["price_at_record"]
    else:
        lo, hi = r.get("entry_low"), r.get("entry_high")
        lo = hi if lo is None else lo
        hi = lo if hi is None else hi
        if lo is None:
            return {"outcome": "NOT_FILLED", "r": None, "reason": "no entry zone"}
        for i, b in enumerate(later):
            if b[0] >= expires:
                break
            if b[3] <= hi and b[2] >= lo:  # the bar traded inside the zone
                entry = min(hi, max(lo, b[1])) if d == 1 else max(lo, min(hi, b[1]))
                i0 = i
                break
        if entry is None:
            if later and later[-1][0] + step >= expires or now >= expires:
                return {"outcome": "NOT_FILLED", "r": None}
            return None
    risk = abs(entry - r["stop"])
    if risk <= 0:
        return {"outcome": "INVALID", "r": None}
    cost = float(r.get("cost") or 0.0)
    for b in later[i0:]:
        t, o, h, l, c = b
        if t >= expires:
            break
        hit_stop = (l <= r["stop"]) if d == 1 else (h >= r["stop"])
        hit_tgt = (h >= r["target"]) if d == 1 else (l <= r["target"])
        if hit_stop:  # also when both are touched in the same bar
            exit_ = o if (o - r["stop"]) * d < 0 else r["stop"]
            return _res("STOP", entry, exit_, d, risk, cost, t + step)
        if hit_tgt:
            return _res("TARGET", entry, r["target"], d, risk, cost, t + step)
    done = [b for b in later[i0:] if b[0] < expires]
    if now >= expires or (done and done[-1][0] + 2 * step > expires):
        if not done:
            return {"outcome": "NO_DATA", "r": None}
        return _res("TIMEOUT", entry, done[-1][4], d, risk, cost, done[-1][0] + step)
    return None


def _res(outcome, entry, exit_, d, risk, cost, when):
    r = ((exit_ - entry) * d - cost) / risk
    return {"outcome": outcome, "entry": round(entry, 2), "exit": round(exit_, 2), "r": round(r, 3),
            "closed_bar": iso(when)}


# ---------------------------------------------------------------- stats
def hilo_stats(entries: list[dict]) -> dict:
    """Live validation summary per case (derived): exceedances, path inside, mean scores of model and baselines on the
    SAME windows. The formal verdict (day-block bootstrap, Holm) is computed by the backend after 30 days."""
    res = {x["data"]["ref"]: x["data"] for x in entries if x["kind"] == "HILO_RESULT"}
    out: dict = {}
    for e in entries:
        if e["kind"] != "HILO":
            continue
        b = out.setdefault(asset_of(e), {}).setdefault(e["data"]["horizon"], {"recorded": 0, "settled": 0, "rows": []})
        b["recorded"] += 1
        r = res.get(e["seq"])
        if r and r.get("outcome") == "SCORED":
            b["settled"] += 1
            b["rows"].append(r)
    for a in out.values():
        for b in a.values():
            rows = b.pop("rows")
            if not rows:
                continue
            n = len(rows)
            for k in ("m", "b1", "b2"):
                b[k] = {"upper_exceeded": round(sum(r[k]["upper_exceeded"] for r in rows) / n, 4),
                        "lower_exceeded": round(sum(r[k]["lower_exceeded"] for r in rows) / n, 4),
                        "inside": round(sum(r[k]["inside"] for r in rows) / n, 4),
                        "path_score": round(sum(r[k]["path_score"] for r in rows) / n, 4),
                        "pinball_up": round(sum(r[k]["pinball_up"] for r in rows) / n, 5),
                        "pinball_down": round(sum(r[k]["pinball_down"] for r in rows) / n, 5)}
    return out


def range_stats(entries: list[dict]) -> dict:
    """Live tracking of the experimental price ranges per asset and horizon: recorded, settled, inside (derived)."""
    res = {x["data"]["ref"]: x["data"] for x in entries if x["kind"] == "RANGE_RESULT"}
    out: dict = {}
    for e in entries:
        if e["kind"] != "RANGE":
            continue
        b = out.setdefault(asset_of(e), {}).setdefault(e["data"]["horizon"],
                                                         {"recorded": 0, "settled": 0, "inside": 0, "last": None})
        b["recorded"] += 1
        r = res.get(e["seq"])
        if r and r["outcome"] in ("INSIDE", "ABOVE", "BELOW"):
            b["settled"] += 1
            b["inside"] += r["outcome"] == "INSIDE"
        b["last"] = {"issued_at": e["data"]["issued_at"], "low": e["data"]["low"], "high": e["data"]["high"],
                     "outcome": (r or {}).get("outcome", "PENDING")}
    return out


def range_rows(entries: list[dict], keep: int = 400) -> list[dict]:
    """One row per recorded range, newest first, for the app's results page (derived; ledger lines never change)."""
    res = {x["data"]["ref"]: x["data"] for x in entries if x["kind"] == "RANGE_RESULT"}
    rows = []
    for e in entries:
        if e["kind"] != "RANGE":
            continue
        d, r = e["data"], res.get(e["seq"], {})
        rows.append({"seq": e["seq"], "asset": asset_of(e), "horizon": d["horizon"], "issued_at": d["issued_at"],
                     "low": d["low"], "high": d["high"], "price_at_issue": d.get("close_at_issue"), "bars": d.get("bars"),
                     "outcome": r.get("outcome", "PENDING"), "close": r.get("close"), "target_bar": r.get("target_bar")})
    rows.sort(key=lambda x: (x["issued_at"], x["seq"]), reverse=True)
    # 2026-12-04: a quota per horizon, so the many 4-hour rows never push the weekly ones out of the app's page
    keep = keep * len(ASSETS) // 4  # the same depth per asset with seven assets as with the first four
    quota = {"4h": keep, "24h": keep // 2, "1w": keep // 4}
    seen: dict = {}
    out = []
    for r in rows:
        seen[r["horizon"]] = seen.get(r["horizon"], 0) + 1
        if seen[r["horizon"]] <= quota.get(r["horizon"], keep):
            out.append(r)
    return out


LIVE_START = datetime(2026, 11, 16, 20, tzinfo=timezone.utc)  # first issue time with the independent issuer
RANGE_HORIZONS = {"XAU": ("4h", "24h", "1w"), "BTC": ("4h", "24h", "1w"), "ETH": ("4h", "24h", "1w"),
                  "SOL": ("4h", "24h", "1w"), "XRP": ("4h", "24h", "1w"), "BNB": ("4h", "24h", "1w"),
                  "DOGE": ("4h", "24h", "1w")}


def gold_open(t: datetime) -> bool:
    """Spot gold trades Sun 18:00 -> Fri 17:00 New York time with a daily break 17:00-18:00 (DST-aware)."""
    n = t.astimezone(NY)
    d, h = n.weekday(), n.hour
    return not (d == 5 or (d == 4 and h >= 17) or (d == 6 and h < 18) or h == 17)


def expected_slots(kind: str, asset: str, h: str, now: datetime, start: datetime = LIVE_START) -> list[datetime]:
    """Issue times that SHOULD have a line by now (the recording window of RANGE_FRESH has passed)."""
    out, t = [], start
    while t <= now - RANGE_FRESH:
        due = (t.hour % 4 == 0) if kind == "HILO" else RANGE_CADENCE[h](t)
        if due and (asset != "XAU" or gold_open(t - timedelta(minutes=30))):
            out.append(t)
        t += timedelta(hours=1)
    return out


def completeness(entries: list[dict], now: datetime) -> dict:
    """Recorded vs expected issues per case (derived). A missed issue can never be recorded later, so this is part of
    every verdict: a sample with holes is reported with its completeness, never silently."""
    have: dict = {}
    for e in entries:
        if e["kind"] in ("HILO", "RANGE"):
            have.setdefault((e["kind"], asset_of(e), e["data"]["horizon"]), {})[e["data"]["issued_at"]] = \
                e["data"].get("source", "server")
    cases = [("HILO", a, h) for a, hs in HILO_CASES.items() for h in hs]
    cases += [("RANGE", a, h) for a, hs in RANGE_HORIZONS.items() for h in hs]
    out = {"since": iso(LIVE_START), "cases": {}}
    for kind, a, h in cases:
        start = LIVE_START
        if a in NEW_ASSETS:  # no issue time is expected before the asset's models existed (its first recorded range)
            first = min((ts(t) for t in have.get((kind, a, h), {})), default=None)
            if first is None:
                continue
            start = first
        exp = expected_slots(kind, a, h, now, start)
        got = have.get((kind, a, h), {})
        missed = [iso(t) for t in exp if iso(t) not in got]
        day = [t for t in exp if t > now - timedelta(hours=24)]
        out["cases"][f"{kind} {a} {h}"] = {
            "expected": len(exp), "recorded": len(exp) - len(missed),
            "rate": round((len(exp) - len(missed)) / len(exp), 4) if exp else None,
            "missed_24h": sum(1 for t in day if iso(t) not in got),
            "by_source": {s: sum(1 for v in got.values() if v == s) for s in sorted(set(got.values()))},
            "missed_last": missed[-5:]}
    return out


def outcome3_rows(entries: list[dict], bars: dict) -> list[dict]:
    """Derived (no new line kind): each recorded BRIEF with a three-outcome forecast, settled from the stored hourly
    bars after its record time — which level was reached first within the window (same hour both: left out)."""
    out = []
    for e in entries:
        if e["kind"] != "BRIEF" or not e["data"].get("outcome3"):
            continue
        d, o = e["data"], e["data"]["outcome3"]
        a = d["asset"]
        t0 = ts(e["recorded_at"])
        rows = sorted((ts(k), v) for k, v in (bars.get((a, "H1")) or {}).items() if ts(k) >= t0.replace(minute=0, second=0, microsecond=0))
        W = int(o.get("window_hours") or 24)
        row = {"asset": a, "date": d["date"], "likely": o.get("likely"), "p": [o["p_down"], o["p_up"], o["p_none"]]}
        if len(rows) < W:
            out.append(dict(row, outcome=None)); continue
        res = "NONE"
        for _, v in rows[:W]:
            dn, up = v[3] <= o["down_level"], v[2] >= o["up_level"]
            if dn and up:
                res = "BOTH"; break
            if dn or up:
                res = "DOWN" if dn else "UP"; break
        out.append(dict(row, outcome=res))
    return out


def outcome3_stats(entries: list[dict], bars: dict) -> dict:
    rows = outcome3_rows(entries, bars)
    settled = [r for r in rows if r["outcome"] in ("DOWN", "UP", "NONE")]
    called = [r for r in settled if r["likely"]]
    return {"recorded": len(rows), "settled": len(settled), "with_likely": len(called),
            "likely_correct": sum(1 for r in called if r["likely"] == r["outcome"]),
            "expected_correct": round(sum(max(r["p"]) for r in called), 2),
            "recent": rows[-10:]}


def brief_rows(entries: list[dict]) -> list[dict]:
    """One row per recorded daily bias, newest first, for the app's results page. Derived only (the ledger lines are
    never changed): outcome is the recorded BRIEF_RESULT (CORRECT / WRONG / NOT_SCORED / NO_DATA) or PENDING."""
    res = {x["data"]["ref"]: x["data"] for x in entries if x["kind"] == "BRIEF_RESULT"}
    rows = []
    for e in entries:
        if e["kind"] != "BRIEF":
            continue
        d, r = e["data"], res.get(e["seq"], {})
        rows.append({"seq": e["seq"], "asset": asset_of(e), "date": d.get("date"), "bias": d.get("bias"),
                     "price": d.get("price_at_record"), "recorded_at": e["recorded_at"],
                     "outcome": r.get("outcome", "PENDING"), "close": r.get("close"),
                     "baseline_up_correct": r.get("baseline_up_correct")})
    rows.sort(key=lambda x: (x["date"] or "", x["seq"]), reverse=True)
    return rows


def stats(entries: list[dict], now: datetime) -> dict:
    """Gold at the top level (unchanged layout), every asset under "assets", strategy scenarios under "scenarios"."""
    out = _stats(entries, now, "XAU")
    out["scenarios"] = scenario_stats(entries)
    out["briefs"] = brief_rows(entries)
    out["ranges"] = range_stats(entries)
    out["range_rows"] = range_rows(entries)
    out["hilo"] = hilo_stats(entries)
    out["completeness"] = completeness(entries, now)
    out["advice"] = advice_stats(entries)
    out["assets"] = {a: _stats(entries, now, a) for a in ASSETS}
    for v in out["assets"].values():
        for k in ("chain_head", "lines", "schema", "updated_at"):
            v.pop(k, None)
    return out


def _stats(entries: list[dict], now: datetime, asset: str) -> dict:
    mine = {e["seq"] for e in entries if e["kind"] in ("REC", "BRIEF") and asset_of(e) == asset}
    recs = {e["seq"]: e for e in entries if e["kind"] == "REC" and e["seq"] in mine}
    briefs = {e["seq"]: e for e in entries if e["kind"] == "BRIEF" and e["seq"] in mine}
    res = [e for e in entries if e["kind"] == "RESULT" and e["data"].get("ref") in mine]
    bres = [e for e in entries if e["kind"] == "BRIEF_RESULT" and e["data"].get("ref") in mine]

    def block(rows):
        scored = [x for x in rows if x["data"].get("r") is not None]
        wins = [x for x in scored if x["data"]["r"] > 0]
        rs = [x["data"]["r"] for x in scored]
        base = [x["data"]["baseline_r"] for x in scored if x["data"].get("baseline_r") is not None]
        eq, peak, dd = 0.0, 0.0, 0.0
        for v in rs:
            eq += v
            peak = max(peak, eq)
            dd = max(dd, peak - eq)
        return {"completed": len(scored), "wins": len(wins), "losses": len(scored) - len(wins),
                "targets": sum(1 for x in scored if x["data"]["outcome"] == "TARGET"),
                "stops": sum(1 for x in scored if x["data"]["outcome"] == "STOP"),
                "timeouts": sum(1 for x in scored if x["data"]["outcome"] == "TIMEOUT"),
                "not_filled": sum(1 for x in rows if x["data"]["outcome"] == "NOT_FILLED"),
                "win_rate": round(len(wins) / len(scored), 4) if scored else None,
                "avg_r": round(sum(rs) / len(rs), 3) if rs else None,
                "total_r": round(sum(rs), 3) if rs else None,
                "max_drawdown_r": round(dd, 3) if rs else None,
                "baseline_avg_r": round(sum(base) / len(base), 3) if base else None}

    by_model: dict[str, list] = {}
    for x in res:
        by_model.setdefault(str(recs[x["data"]["ref"]]["data"].get("model_version")), []).append(x)
    by_hz: dict[str, list] = {}
    for x in res:
        by_hz.setdefault(recs[x["data"]["ref"]]["data"]["horizon"], []).append(x)
    scored_b = [x for x in bres if x["data"]["outcome"] in ("CORRECT", "WRONG")]
    own = [e for e in entries if e["seq"] in mine]
    first = own[0]["recorded_at"] if own else None
    done_refs = {x["data"]["ref"] for x in res}
    recent = []
    for x in res[-30:][::-1]:
        r = recs[x["data"]["ref"]]["data"]
        recent.append({"seq": x["data"]["ref"], "recorded_at": recs[x["data"]["ref"]]["recorded_at"],
                       "horizon": r["horizon"], "side": r["side"], "outcome": x["data"]["outcome"],
                       "r": x["data"].get("r"), "model_version": r.get("model_version")})
    return {
        "schema": 1, "updated_at": iso(now), "chain_head": entries[-1]["hash"] if entries else GENESIS,
        "lines": len(entries), "tracking_since": first,
        "days_tracked": (now - ts(first)).days if first else 0,
        "recommendations": dict(block(res), published=len(recs),
                                open=sum(1 for s in recs if s not in done_refs)),
        "by_horizon": {k: block(v) for k, v in sorted(by_hz.items())},
        "by_model": {k: block(v) for k, v in sorted(by_model.items())},
        "analysis": {"days": len(briefs), "scored": len(scored_b),
                     "correct": sum(1 for x in scored_b if x["data"]["outcome"] == "CORRECT"),
                     "accuracy": round(sum(1 for x in scored_b if x["data"]["outcome"] == "CORRECT") / len(scored_b), 4)
                     if scored_b else None,
                     "baseline_accuracy": round(sum(1 for x in scored_b if x["data"]["baseline_up_correct"]) / len(scored_b), 4)
                     if scored_b else None},
        "recent": recent,
    }


def advice_stats(entries: list[dict]) -> dict:
    adv = {e["seq"]: e for e in entries if e["kind"] == "ADVICE"}
    rows = []
    for r in entries:
        if r["kind"] == "ADVICE_RESULT" and r["data"].get("outcome") == "SCORED" and r["data"]["ref"] in adv:
            a = adv[r["data"]["ref"]]["data"]
            rows.append({"asset": a["asset"], "date": a["date"], "hold_advice": a["hold"]["advice"],
                         "cash_advice": a["cash"]["advice"], "mix": a["hold"].get("mix"), "result": r["data"]})
    s = ADV.stats(rows)
    s["recorded"] = len(adv)
    return s


def write_stats(led: Ledger, now: datetime) -> dict:
    s = stats(led.entries, now)
    s["outcome3"] = outcome3_stats(led.entries, led.bars)
    (led.root / "stats.json").write_text(json.dumps(s, ensure_ascii=False, indent=1), encoding="utf-8")
    return s


def write_checks(led: Ledger, now: datetime, keep: int = 300) -> None:
    """Operational cross-checks (ledger-action vs server on the same issue). Not part of the chain or of stats."""
    p = led.root / "crosscheck.json"
    try:
        old = json.loads(p.read_text(encoding="utf-8")) if p.exists() else []
    except ValueError:
        old = []
    new = [dict(c, run=iso(now)) for c in led.checks]
    if new:
        p.write_text(json.dumps((old + new)[-keep:], indent=0), encoding="utf-8")


def main(argv):
    root = Path(__file__).resolve().parent
    now = datetime.now(timezone.utc)
    led = Ledger(root)
    errs = led.verify()
    if argv[:1] == ["verify"]:
        recomputed = stats(led.entries, now)
        stored = json.loads((root / "stats.json").read_text(encoding="utf-8")) if (root / "stats.json").exists() else {}
        for k in ("chain_head", "lines", "recommendations", "analysis", "by_model"):
            if k in stored and canon(stored[k]) != canon(recomputed[k]):
                errs.append(f"stats.json '{k}' does not match the ledger")
        print("\n".join(errs) if errs else f"OK — {len(led.entries)} lines, head {led.head()[:16]}…")
        return 1 if errs else 0
    if argv[:1] == ["update"] and len(argv) >= 2:
        if errs:
            print("refusing to append to a broken chain:\n" + "\n".join(errs))
            return 1
        n = 0
        for f in argv[1:]:  # one snapshot per asset
            snap = None
            try:
                snap = json.loads(Path(f).read_text(encoding="utf-8"))
            except Exception as exc:  # noqa: BLE001 — server asleep/unreachable: still resolve on stored bars
                print(f"{f}: no snapshot ({exc})")
            if snap and snap.get("as_of"):
                n += len(led.ingest(snap, now))
        led._resolve(now)
        led.save_bars()
        write_stats(led, now)
        write_checks(led, now)
        for c in led.checks:
            print("CROSSCHECK", "agree" if c["agree"] else "DISAGREE", c["kind"], c["asset"], c["horizon"],
                  c["issued_at"], c["max_rel_diff"])
        print(f"{n} new lines; head {led.head()[:16]}…")
        return 0
    print("usage: ledger.py update SNAPSHOT.json [SNAPSHOT2.json ...] | ledger.py verify")
    return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
