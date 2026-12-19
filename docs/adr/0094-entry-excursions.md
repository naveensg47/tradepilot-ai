# 0094 · Bound price excursions and measure fixed target economics

Offline diagnostic on the previously inspected ADR 0092 trades. No strategy selection, new holdout, changes to configured targets or order routing. Reserve V52 unused.

Measure each resolved trade from its simulated entry fill. Count complete held bars, including the final bar on a time exit. For intrabar exits, include only the final open and known trigger in the lower bound, and the whole final range in the upper bound. This brackets the unknown sequence within a five-minute bar. Separate stops whose bar also traded through target. Keep simulator stop-first and maker queue assumptions.

Report both directions together and separately, for each symbol, period, cost case and strategy. Count actual targets, net-positive targets, and non-target trades whose lower bound reached half target. Compare mean realized target and non-target net R. Where the latter is negative and the former positive, report the target share required for zero mean if both conditional means stayed fixed. This is descriptive and cannot forecast a change in targets or stops.
