"""The on-phone engine's parity fixtures are regenerated whenever the server code they mirror changes."""
import subprocess
import sys
from pathlib import Path


def test_engine_fixtures_are_current():
    root = Path(__file__).resolve().parents[1]
    r = subprocess.run([sys.executable, "tools/engine_fixtures.py", "--check"], cwd=root, capture_output=True, text=True)
    assert r.returncode == 0, r.stdout + r.stderr
