#!/usr/bin/env python3
"""The public snapshots WITHOUT the Render server (owner 2026-12-20): the server's own code, run in-process.

Usage: python3 tools/local_snapshot.py OUT_DIR [ASSET ...]
Writes OUT_DIR/snap_<ASSET>.json exactly as GET /public/snapshot?asset=<ASSET> would return them. The app is built with
the same settings the server uses (models and market data downloaded from this public repository; gold from Twelve
Data with the TWELVEDATA_API_KEY environment variable). An asset that fails is skipped — the caller falls back to the
server for it. Exit code 0 always.
"""
from __future__ import annotations

import json
import os
import sys
import tempfile
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "backend"))


def main(argv: list[str]) -> int:
    out = Path(argv[1] if len(argv) > 1 else "."); out.mkdir(parents=True, exist_ok=True)
    assets = [a.upper() for a in argv[2:]] or ["XAU", "BTC", "ETH", "SOL", "XRP", "BNB", "DOGE"]
    os.environ.setdefault("GOLDQUANT_DATA_REPO", "derbalali76-web/gold-ai-quant")
    os.environ.setdefault("GOLDQUANT_DATA_DIR", tempfile.mkdtemp(prefix="gq-"))
    from fastapi.testclient import TestClient
    from goldquant.api import create_app
    t0 = time.time()
    c = TestClient(create_app())
    while time.time() - t0 < 300:            # the models and market data arrive in a background download
        cl = (c.get("/health").json() or {}).get("cloud") or {}
        if not cl.get("enabled") or cl.get("last_sync_ok") is not None:
            print("local snapshot: repository sync", "ok" if cl.get("last_sync_ok") else f"failed: {cl.get('error')}", flush=True)
            break
        time.sleep(3)
    for a in assets:
        t = time.time()
        try:
            r = c.get(f"/public/snapshot?asset={a}")
            if r.status_code == 200 and r.json():
                (out / f"snap_{a}.json").write_text(json.dumps(r.json()))
                print(f"{a}: local snapshot in {time.time() - t:.0f} s", flush=True)
                for o in r.json().get("outlooks") or []:   # 2026-12-21: the levels each frame was built from, in the log
                    if o.get("horizon") in ("WEEK", "MONTH"):
                        print(f"   {o['horizon']}: {o.get('action')} S {o.get('supports')} R {o.get('resistances')}", flush=True)
            else:
                print(f"{a}: local snapshot HTTP {r.status_code} — the server will be asked", flush=True)
        except Exception as e:  # noqa: BLE001
            print(f"{a}: local snapshot failed ({str(e)[:150]}) — the server will be asked", flush=True)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
