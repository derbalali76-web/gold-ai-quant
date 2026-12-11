#!/usr/bin/env python3
"""direction-0.1 (PREREG.md)."""
import importlib.util, json, sys
from pathlib import Path
import numpy as np, pandas as pd
from sklearn.linear_model import LogisticRegression
from sklearn.ensemble import HistGradientBoostingClassifier
from sklearn.preprocessing import StandardScaler
from sklearn.pipeline import make_pipeline
ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "backend"))
s = importlib.util.spec_from_file_location("ar", ROOT / "research" / "account_rules" / "run.py")
AR = importlib.util.module_from_spec(s); s.loader.exec_module(AR)
TRAIN_END = pd.Timestamp("2024-12-01T00:00:00Z"); HOLD = pd.Timestamp("2026-06-01T00:00:00Z")
ASSETS = ["XAU", "BTC", "ETH", "SOL"]
FR = {"HOURS": ("1h", 24, "4h", [1, 4, 12, 24, 72, 168]), "WEEK": ("1D", 7, "1D", [1, 3, 7, 14, 30, 90]),
      "MONTH": ("1D", 30, "1D", [3, 7, 14, 30, 90, 180])}


def feats(c, h, l, lbs):
    f = pd.DataFrame(index=c.index)
    for k in lbs:
        f[f"r{k}"] = np.log(c / c.shift(k))
    for m in (20, 50, 200):
        f[f"ma{m}"] = c / c.rolling(m).mean() - 1
    d = c.diff(); up = d.clip(lower=0).rolling(14).mean(); dn = (-d.clip(upper=0)).rolling(14).mean()
    f["rsi"] = 100 - 100 / (1 + up / dn.replace(0, np.nan))
    tr = pd.concat([h - l, (h - c.shift()).abs(), (l - c.shift()).abs()], axis=1).max(axis=1)
    f["atr"] = tr.rolling(14).mean() / c
    for w in (20, 60):
        f[f"hi{w}"] = c / h.rolling(w).max() - 1; f[f"lo{w}"] = c / l.rolling(w).min() - 1
    return f


def frame(hz):
    rule, H, step, lbs = FR[hz]
    bars = {a: AR.load(a)["H1"] for a in ASSETS}
    agg = {"open": "first", "high": "max", "low": "min", "close": "last"}
    B = {a: (b if rule == "1h" else b.resample(rule).agg(agg).dropna()) for a, b in bars.items()}
    btc = feats(B["BTC"]["close"], B["BTC"]["high"], B["BTC"]["low"], lbs).add_prefix("btc_")
    rows = []
    for a in ASSETS:
        b = B[a]; c = b["close"]
        f = feats(c, b["high"], b["low"], lbs)
        f = f.join(btc.reindex(f.index, method="ffill"))
        fut = c.shift(-H)
        f["y"] = (fut > c).astype(float).where(fut.notna())
        f["mom"] = (f[f"r{H if H in lbs else lbs[-1]}"] > 0).astype(int) if (H in lbs) else (f[f"r{lbs[-1]}"] > 0).astype(int)
        if rule == "1h":
            f = f[f.index.hour % 4 == 0]
        f["a"] = a
        rows.append(f)
    df = pd.concat(rows).replace([np.inf, -np.inf], np.nan).dropna()
    df.index = df.index + pd.Timedelta(rule if rule != "1D" else "1D")   # the moment the bar is closed = decision time
    return df


def main():
    rep = {}
    for hz in FR:
        df = frame(hz)
        X = pd.get_dummies(df.drop(columns=["y", "mom"]), columns=["a"], dtype=float)
        y = df["y"].astype(int)
        tr = df.index < TRAIN_END; dv = (df.index >= TRAIN_END) & (df.index < HOLD); ho = df.index >= HOLD
        models = {"logit": make_pipeline(StandardScaler(), LogisticRegression(C=0.3, max_iter=2000)),
                  "gbt": HistGradientBoostingClassifier(max_depth=3, learning_rate=0.05, max_iter=300, l2_regularization=1.0)}
        res = {}
        for nm, m in models.items():
            m.fit(X[tr], y[tr])
            p = m.predict_proba(X)[:, 1]
            r = {}
            for part, mk in (("dev", dv), ("hold", ho)):
                pp, yy = p[mk], y[mk].to_numpy()
                conf = (pp >= 0.6) | (pp <= 0.4)
                r[part] = {"n": int(mk.sum()), "acc": round(float(((pp > 0.5) == yy).mean()) * 100, 1),
                           "always_up": round(float(yy.mean()) * 100, 1),
                           "momentum": round(float((df["mom"][mk].to_numpy() == yy).mean()) * 100, 1),
                           "conf_share": round(float(conf.mean()) * 100, 1),
                           "conf_acc": round(float(((pp[conf] > 0.5) == yy[conf]).mean()) * 100, 1) if conf.any() else None,
                           "by_asset": {a: round(float(((pp[(df["a"][mk] == a).to_numpy()] > 0.5) ==
                                                         yy[(df["a"][mk] == a).to_numpy()]).mean()) * 100, 1) for a in ASSETS}}
            res[nm] = r
        cand = max(res, key=lambda k: res[k]["dev"]["acc"])
        ok = all(res[cand][p]["acc"] >= 55 and res[cand][p]["acc"] - max(res[cand][p]["always_up"], 100 - res[cand][p]["always_up"],
                 res[cand][p]["momentum"]) >= 3 for p in ("dev", "hold"))
        rep[hz] = {"candidate": cand, "passes": ok, "models": res}
        print(hz, json.dumps(rep[hz]), flush=True)
    (Path(__file__).parent / "report.json").write_text(json.dumps(rep, indent=1) + "\n")


if __name__ == "__main__":
    main()
