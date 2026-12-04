"""Price rounding that keeps meaning for cheap coins (owner 2026-12-04: XRP, BNB, DOGE added).

Two decimals are right for gold, BTC, ETH, SOL, BNB (all >= 10 $) and are kept unchanged for them; XRP (~2 $) needs
four and DOGE (~0.2 $) six, otherwise a support and the price round to the same number."""


def px(x: float) -> float:
    a = abs(float(x))
    return round(float(x), 2 if a >= 10 else 4 if a >= 1 else 6)
