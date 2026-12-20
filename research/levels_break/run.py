#!/usr/bin/env python3
"""levels-break-0.1 (PREREG.md)."""
import importlib.util, json, sys
from pathlib import Path
import numpy as np
import pandas as pd
ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "backend"))
from goldquant import levels as LV  # noqa: E402
s = importlib.util.spec_from_file_location("ar", ROOT / "research" / "account_rules" / "run.py")
AR = importlib.util.module_from_spec(s); s.loader.exec_module(AR)
AR.SYM.update({"XRP": "XRPUSDT", "BNB": "BNBUSDT", "DOGE": "DOGEUSDT"})
out = {"version": "levels-break-0.1", "cells": {}}
for a in ("XAU", "BTC", "ETH", "SOL", "XRP", "BNB", "DOGE"):
    try:
        b = AR.load(a)
        piv = pd.concat([LV.pivots(b[tf], tf) for tf in ("M15", "H1", "H4") if len(b[tf])])
        ev = LV.level_events(b["H1"], piv)
    except Exception as e:  # noqa: BLE001
        print(a, "failed:", str(e)[:200], flush=True); continue
    if ev.empty:
        print(a, "no events", flush=True); continue
    ev["score"] = ev[LV.FEATURES].apply(lambda r: sum(LV.HEURISTIC_W[k] * r[k] for k in LV.FEATURES), axis=1)
    cut = int(len(ev) * 0.6)
    ref = np.sort(ev["score"].to_numpy()[:cut])
    pct = np.searchsorted(ref, ev["score"].to_numpy(), side="right") / len(ref) * 100
    ev["label"] = np.where(pct >= 67, "STRONG", np.where(pct >= 34, "MEDIUM", "WEAK"))
    ev["part"] = ["E"] * cut + ["C"] * (len(ev) - cut)
    for side_v, side in ((-1, "RES"), (1, "SUP")):
        for lab in ("STRONG", "MEDIUM", "WEAK"):
            g = ev[(ev["side"] == side_v) & (ev["label"] == lab)]
            e, c = g[g["part"] == "E"], g[g["part"] == "C"]
            re_, rc = (1 - e["hold"].mean()) if len(e) else None, (1 - c["hold"].mean()) if len(c) else None
            ok = len(e) >= 100 and len(c) >= 100 and abs(rc - re_) * 100 <= 5
            cell = {"n_est": int(len(e)), "n_check": int(len(c)), "rate_est": None if re_ is None else round(100 * re_, 1),
                    "rate_check": None if rc is None else round(100 * rc, 1), "rate_all": round(100 * (1 - g["hold"].mean()), 1) if len(g) else None,
                    "pass": bool(ok)}
            out["cells"][f"{a}|{side}|{lab}"] = cell
            print(a, side, lab, json.dumps(cell), flush=True)
(Path(__file__).parent / "report.json").write_text(json.dumps(out, indent=1))
print("PASSED", sum(1 for c in out["cells"].values() if c["pass"]), "of", len(out["cells"]), flush=True)
