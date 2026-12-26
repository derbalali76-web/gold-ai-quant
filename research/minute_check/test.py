"""now-calls-0.1 — the one test of PREREG.md. Read-only on the record; prints totals, never prices. Standard library.
    python3 research/now_calls/test.py REPO            (the registered window)
    python3 research/now_calls/test.py REPO --past     (the 16 days that suggested the idea: a check of the code, not evidence)"""
import collections, json, random, sys, time, urllib.request
from bisect import bisect_left
from datetime import datetime, timezone

FEE = {"BTC": .0016, "ETH": .0016, "SOL": .0022, "XRP": .0022, "BNB": .0016, "DOGE": .0022}     # both ways, as the record
T = lambda s: datetime.fromisoformat(s.replace("Z", "+00:00")).replace(tzinfo=timezone.utc).timestamp()
PAST = "--past" in sys.argv
A, B = (T("2026-12-10T00:00:00Z"), T("2026-12-24T00:00:00Z")) if PAST else (T("2026-12-26T12:00:00Z"), T("2027-02-04T00:00:00Z"))
L = sys.argv[1] + "/studies/"
LATE, HOURS, MIN_N, MAX_DD, PARTS = 5, 48, 150, 10.0, 4


def get(u):
    for k in range(6):
        try:
            with urllib.request.urlopen(urllib.request.Request(u, headers={"User-Agent": "aq"}), timeout=30) as r:
                return json.loads(r.read())
        except Exception:                                                   # noqa: BLE001
            time.sleep(4 * (k + 1))
    raise SystemExit("prices not available")


def minutes(a):
    out, t, end = {}, int(A * 1000), int((B + 3 * 86400) * 1000)
    while t < min(end, time.time() * 1000):
        r = get(f"https://data-api.binance.vision/api/v3/klines?symbol={a}USDT&interval=1m&startTime={t}&limit=1000")
        if not r:
            break
        for k in r:
            out[k[0] // 1000] = tuple(map(float, k[1:5]))
        t = r[-1][0] + 60000
    ks = sorted(k for k in out if k < time.time() - 60)
    return ks, [out[k] for k in ks]


def replay(a, sd, ks, bs, i):
    """Enter at the open of minute i. The record's exits, minute by minute: (net %, closing time) or None if unfinished."""
    e = bs[i][0]; tp = e * 1.0065; pk = None; m = (lambda p: p) if sd > 0 else (lambda p: 2 * e - p)
    lvl = lambda p: max(p * .996, tp)

    def end(x, j):
        b, s = (e, m(x)) if sd > 0 else (m(x), e)
        return (s * (1 - FEE[a] / 2) / (b * (1 + FEE[a] / 2)) - 1) * 100, ks[j]
    for j in range(i, len(ks)):
        o, h, l, c = bs[j]
        if sd < 0:
            o, h, l, c = m(o), m(l), m(h), m(c)
        if pk is not None:
            if l <= lvl(pk):
                return end(min(lvl(pk), o), j)
            pk = max(pk, h)
        elif l <= e * .95:
            return end(min(e * .95, o), j)
        elif h >= tp:
            pk = h
            if c <= lvl(pk):
                return end(tp, j)
        elif ks[j] - ks[i] >= HOURS * 3600:
            return end(o, j)
    return None


mean = lambda z: sum(z) / len(z) if z else float("nan")


def bound(rows):
    """95 % interval of the mean, whole days drawn again (10,000 times, fixed seed)."""
    by = collections.defaultdict(list)
    for d, v in rows:
        by[d].append(v)
    days, rg = list(by.values()), random.Random(20261226)
    m = sorted(mean([v for _ in days for v in rg.choice(days)]) for _ in range(10000))
    return m[250], m[9749]


def user(rows):
    """One person: capital in 4 equal parts, awake 08:00-24:00 Algiers, takes a call when a part is free. Average of 500
    orders of the calls that come in the same minute; the drop is measured on closed trades."""
    res = []
    for s in range(500):
        rg = random.Random(s); part = [[0, 1 / PARTS] for _ in range(PARTS)]; ev = []; n = 0
        for t, _, v, c in sorted((t, rg.random(), v, c) for t, v, c in rows):
            if not 8 <= datetime.fromtimestamp(t + 3600, timezone.utc).hour <= 23:
                continue
            p = next((p for p in part if p[0] <= t), None)
            if p is None:
                continue
            n += 1; ev.append((c, p[1] * v / 100)); p[1] *= 1 + v / 100; p[0] = c
        eq = top = 1.0; dd = 0.0
        for _, g in sorted(ev):
            eq += g; top = max(top, eq); dd = max(dd, (1 - eq / top) * 100)
        res.append(((sum(p[1] for p in part) - 1) * 100, dd, n))
    return [mean([r[k] for r in res]) for k in range(3)]


def main():
    calls = collections.defaultdict(list)
    for f, sd in (("our_trades_05.jsonl", 1), ("our_sells_06.jsonl", -1)):
        for x in open(L + f):
            r = json.loads(x); d = r["data"]
            if r["kind"] == "OPEN" and d["asset"] in FEE and str(d.get("kind") or "").endswith("_NOW") and A <= T(d["opened"]) < B:
                calls[d["asset"]].append((sd, T(d["opened"])))
    diff, own, rows, open_, split = [], [], [], 0, collections.defaultdict(list)
    for a, l in calls.items():
        ks, bs = minutes(a); rnd = collections.defaultdict(list)
        for i, k in enumerate(ks):
            if k % 3600 == 0 and A <= k < B:
                for sd in (1, -1):
                    r = replay(a, sd, ks, bs, i)
                    if r:
                        rnd[sd, k // 86400].append(r[0])
        for sd, t in l:
            i = bisect_left(ks, t) + LATE
            r = replay(a, sd, ks, bs, i) if i < len(ks) else None
            if r is None:
                open_ += 1; continue
            d = t // 86400; own.append((d, r[0])); rows.append((ks[i], r[0], r[1])); split["buy" if sd > 0 else "sell"].append(r[0])
            if rnd[sd, d]:
                diff.append((d, r[0] - mean(rnd[sd, d])))
    n = len(own); lo, hi = bound(diff); a, b = bound(own); u = user(rows)
    print("window", "PAST (not evidence)" if PAST else "registered", "| calls", n, "| unfinished", open_)
    print(f"1. minus a random hour, same asset and day: {mean([v for _, v in diff]):+.3f} %  95 % [{lo:+.3f}, {hi:+.3f}]")
    print(f"2. net per call: {mean([v for _, v in own]):+.3f} %  95 % [{a:+.3f}, {b:+.3f}]  " + "  ".join(f"{k} {mean(v):+.3f} ({len(v)})" for k, v in split.items()))
    print(f"3. one person, 4 parts, awake hours: {u[0]:+.1f} %  deepest drop {u[1]:.1f} %  calls taken {u[2]:.0f}")
    ok = n >= MIN_N and lo > 0 and mean([v for _, v in own]) > 0 and u[0] > 0 and u[1] <= MAX_DD
    print("verdict:", "too few calls" if n < MIN_N else "PASSED" if ok else "FAILED")


main()
