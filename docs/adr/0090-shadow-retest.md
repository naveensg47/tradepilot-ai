# 0090 · Closed-minute evidence after a chase veto

Proposed for review, 17 December 2026

The watcher persists both ordinary expiry and a skipped jump as EXPIRED. Only a recorded jump with the known no-chase reason qualifies for this replay. A missing or changed reason suppresses the study. Exclude re-entry plans. Keep the original status and the existing to-expiry hypothetical separate.

Use only the one-minute history already requested by DayReplayService. Ignore the veto minute because its extrema can precede the decision. On each subsequent complete minute, check for missing or duplicate evidence, the original stop and TP1, then a retest. Both extremes or a target and retest together leave the path ambiguous. A stop invalidates the observation. Require the candle to span the original trigger and close between that trigger and one third of the move to TP1, inclusive, strictly before expiry. Apply the same signed rule to shorts. Partial minutes cannot confirm a retest. Stop at the first decisive observation.

Only the full historical response includes this evidence. The UI gates it by observation time and the as-of service removes it. Existing whole-day summaries remain retrospective. An omitted minute, later correction or unavailable tick path can change interpretation. The study cannot establish whether the thesis survived, whether a fill was possible or what historical risk limits would have allowed.

No order, strategy, risk, configuration, schema, data feed or account access changes. Future recovery simulations need independent point-in-time admission evidence, a revised trade plan and cost-aware fills before any outcome classification.
