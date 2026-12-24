"""owner 2026-12-24: forced update — the server names the oldest Android build allowed to run."""
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from fastapi.testclient import TestClient  # noqa: E402
from goldquant import api  # noqa: E402


def test_min_build_default_and_override(monkeypatch):
    c = TestClient(api.create_app(":memory:"))
    assert c.get("/app/min-build").json() == {"min_build": api.MIN_APP_BUILD}
    monkeypatch.setenv("GOLDQUANT_MIN_BUILD", "700")
    assert c.get("/app/min-build").json() == {"min_build": 700}
    monkeypatch.setenv("GOLDQUANT_MIN_BUILD", "x")
    assert c.get("/app/min-build").json() == {"min_build": api.MIN_APP_BUILD}
