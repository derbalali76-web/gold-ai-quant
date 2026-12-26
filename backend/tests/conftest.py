import sys
from pathlib import Path

import pytest

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))

from goldquant.providers.demo import DemoProvider, generate_m1, resample  # noqa: E402


@pytest.fixture(autouse=True)
def _launch_over(monkeypatch, request):
    """The free launch months (2026-12-26) are over in every test but their own: the older tests check the 30-day trial."""
    if "free_launch" not in request.node.nodeid:
        monkeypatch.setenv("GOLDQUANT_FREE_UNTIL", "2026-01-01")


@pytest.fixture(scope="session")
def demo():
    return DemoProvider()


@pytest.fixture(scope="session")
def demo_bars():
    m1 = generate_m1()
    return {tf: resample(m1, tf) for tf in ("M15", "M30", "H1", "H4")}
