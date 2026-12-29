# 0174 — Replay skipped entries on the decision clock

Proposed for independent review. No migration or change to trading authority.

## Decision

Reuse the recorded five-minute decisions, closed prices, frozen forward evidence and cost models. The monitor reports overdue slots when forward monitoring is enabled. Deliberate AI throttling can coexist with timely decisions. Missing bars and missing decisions are separate evidence gaps. An offline process cannot alert on its own failure.

Compare skipping (zero incremental points) with a hypothetical continuation on the same bars. Use the last three complete bars as a box. Watch three closes for a break, retire an opposing thesis in the simulation and require the next close to hold. Reject spent targets and poor remaining reward after stressed friction. Simulate entry at the following open. A blocked plan uses the next grid boundary and its original target distance. Exclude overlapping account positions through entry. Missing evidence cannot produce a win.

Use a common endpoint 70 minutes after the anchor, adverse stop priority on ambiguous bars, gap-aware stops, target penetration, fees, slippage and funding. Record normal and stressed results separately. The simulated stop and payoff threshold belong exclusively to research. Neither alters a user setting.

## Limits

Overlapping trials are dependent. Their mean measures this selected sample, with no portfolio sizing or capital constraints. A payoff filter alone cannot establish positive expectancy. Require independent forward evidence before considering promotion. Other management rules including the sideways trial yielding to another trade are outside this counterfactual.

Market decisions are shared. Exposure exclusions and closed fills are scoped to the authenticated caller and selected venue. Use India calendar days including the current partial day. Excursions use whole candles only. Post-exit movement is descriptive and cannot justify holding longer on its own.

## Review clarification

Only exact five-minute grid rows qualify as scheduled decisions. Strategy rows offset by milliseconds and stop-out retries are outside this comparison. Require five-minute coverage only after the latest known selection of a five-minute style, or for an unchanged five-minute default. The database retains only the latest style choice. Mark absent checks before that choice or under a slower style as NOT_SCHEDULED and exclude them from warnings and coverage. Actual recorded checks remain inspectable. This report cannot certify the separate 15-minute or hourly schedule.
