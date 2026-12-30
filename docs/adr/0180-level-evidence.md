# 0180 — Can recorded calls or skipped level tests support a trade?

Proposed. Offline only. Register before outcomes. Do not rerun the generic level or volume search of ADR 0122. Leave A6 and B dates, production decisions, settings and risk untouched.

## D4 first

Use scheduled and other stored level calls exactly as recorded in analysis_run for BTCUSD and XAUTUSD from 11 December 2026 UTC. Score complete 36-hour cohorts through 30 December 00:00 UTC exclusive using local five-minute candles, with no bridging gaps. Preserve ADR 0122 repeat and changed-call handling. Report right versus wrong at equal distance. A winning reversal alone cannot distinguish a fake break from a turn. Require a penetration of at least one market tick before returning for FAKE_BREAK, no penetration for TURN_BACK and continuation for BREAK. Exclude unresolved side ordering from positive credit. Show both directional and strict label accuracy. Report counts by call type without selecting a winner. This is calibration, not a simulated fill.

## D1 and D5 together, D2 descriptive only

Account for the fixed C1 nearby-level cohort of 525, including unusable rows. Use recorded setup direction and target level, with no hindsight reconstruction. Require the close to match the local candle, level still ahead at the first subsequent five-minute open and twelve complete bars. Measure first close strictly beyond the level within that hour. For every eligible row compare a market entry held for the hour with staying flat, and separately measure continuation entered at the open after the first break through the original end. Abstentions contribute zero. Never count the break candle as post-break profit. Use ADR 0177 costs and signed funding. Compare against random entries in the same market, UTC week, direction and 50-day trend side. Use one observation per hour for the evidence check, retaining the first eligible row before seeing the break. Report D2 by matching the frozen level price to recorded kinds, without tests per type or searches for a best kind.

## D6 throughout

These historical dates have been explored. No deployment decision. Four primary comparisons across both markets (one D4 strict and one D5 continuation per instrument). D4 must exceed 50% on both accuracy measures, with a one-sided 99% Wilson lower bound above 50% for strict accuracy and a whole-day sign test against half. D5 must be positive including abstentions and beat the matched random reference. Require at least eight informative days, 30 resolved calls or 30 continuation entries and one-sided p <= .05/4 for the relevant sign and random tests. Flip contributions together by UTC decision day. No repeated evaluation. A new independent period is required before promotion. Only if one of these screens clears, check whether timestamped pre-decision order flow covers at least 90% of that sample and register a follow-up before any D3 outcome test. No standalone volume rule.
