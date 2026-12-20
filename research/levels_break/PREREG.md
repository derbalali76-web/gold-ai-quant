# levels-break-0.1 — pre-registered before running (owner 2026-12-20 «نعم»)
Question: how often does the price break a level AND hold beyond it, by asset, by side and by the level's strength label?
Events: goldquant.levels.level_events (the same events the level model trains on). "Break" = the event's label hold == 0:
a close beyond the band by BREAK_ATR × ATR before the price moved HOLD_ATR × ATR away on the other side, within 12 hours.
Side: an approach from below = a resistance (the up scenario); from above = a support (the down scenario).
Strength label: the app's label — percentile of the heuristic score (HEURISTIC_W) among the reference scores:
>= 67 STRONG, >= 34 MEDIUM, else WEAK (the reference = the events of the estimation part).
Split by time: the first 60 % of events estimate the break rate; the last 40 % check it.
A cell (asset × side × label) PASSES when: both parts have >= 100 events and |rate_check − rate_estimate| <= 5 points.
Passed cells are shown in the app as «نسبة الاختراق» (the rate on ALL events of the cell); other cells stay «غير مختبرة».
The thresholds above are fixed before the run and are not changed after seeing the result.

## Result (CI run 50669010985, 2026-12-20)
40 of 42 cells pass (ETH SUP WEAK and DOGE RES WEAK fail on the 5-point check). Break rates lie between 41.5 % and 49 %
in every cell. The strength label barely separates them: gold resistances STRONG 46.9 %, MEDIUM 46.4 %, WEAK 49.0 %.
Reading: about one approach in two breaks through within 12 hours, whatever the label; the label is not a strong guide.
