import json, glob, math
from pathlib import Path
HERE = Path(__file__).resolve().parent
rows = [r for f in sorted(glob.glob(str(HERE / "support_samples_*.json"))) for r in json.load(open(f))]
def wilson(k, n, z=1.96):
    if n == 0: return [None, None]
    p = k / n; d = 1 + z*z/n; c = p + z*z/(2*n); a = z*math.sqrt(p*(1-p)/n + z*z/(4*n*n))
    return [round((c-a)/d, 3), round((c+a)/d, 3)]
def st(rs):
    n = len(rs); k = sum(r["res"] == "BOUNCE" for r in rs)
    return {"n": n, "bounce": round(k/n, 3) if n else None, "wilson95": wilson(k, n),
            "break": round(sum(r["res"] == "BREAK" for r in rs)/n, 3) if n else None}
strong = lambda r: r["tests"] >= 3 and r["ntf"] >= 2
out = {}
for per in ("dev", "holdout"):
    P = [r for r in rows if r["per"] == per]
    out[per] = {"ALL": st(P), "STRONG": st([r for r in P if strong(r)]), "WEAK": st([r for r in P if not strong(r)]),
                "flip": st([r for r in P if r["flip"]]), "no_flip": st([r for r in P if not r["flip"]])}
    for a in ("XAU", "BTC", "ETH", "SOL"):
        out[per][a] = {"STRONG": st([r for r in P if r["asset"] == a and strong(r)]), "WEAK": st([r for r in P if r["asset"] == a and not strong(r)])}
    for k in (1, 2, 3, 4, 5):
        out[per][f"tests{k}{'+' if k == 5 else ''}"] = st([r for r in P if (r["tests"] == k if k < 5 else r["tests"] >= 5)])
d = {p: (out[p]["STRONG"]["bounce"] or 0) - (out[p]["WEAK"]["bounce"] or 0) for p in out}
h = out["holdout"]
out["verdict"] = ("USEFUL" if d["dev"] >= .08 and d["holdout"] >= .08 and h["STRONG"]["n"] >= 80 else
                  "NO_DIFFERENCE" if abs(d["holdout"]) < .04 else "UNCLEAR")
out["diff_strong_minus_weak"] = {k: round(v, 3) for k, v in d.items()}
out["usually_bounces_70"] = bool(h["STRONG"]["bounce"] and h["STRONG"]["bounce"] >= .70)
json.dump(out, open(HERE / "support_report.json", "w"), indent=1)
for p in ("dev", "holdout"):
    print(p, {k: out[p][k] for k in ("ALL", "STRONG", "WEAK")})
print(out["verdict"], out["diff_strong_minus_weak"], out["usually_bounces_70"])
