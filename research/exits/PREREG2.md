# exits-0.2 — written before any result (owner 2026-12-15: «أعد الصفقات السابقة مع غلق العالقة بعد يوم أو يومين
# مهما كان سعرها؛ الذهب لا يُغلق أيام العطل»)

Same samples, entries and exits as exits-0.1 (PREREG.md), all 7 assets, no pause, no cap.
New: a trade that has not reached its target after T hours of an open market (gold: hourly bars only exist while it
trades, so weekends do not count) is closed at that hour's close, whatever the price. Winners follow the same clock.
Variants: BASE (no stop), A (level exit), T24, T48, A+T48.
Choice: between T24 and T48 the higher total net; reported with its max drawdown and per-asset nets beside BASE and A.
The owner then decides; the report states plainly if the chosen one is still negative.
