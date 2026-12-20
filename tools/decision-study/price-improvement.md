# Can a better fill pay for trading costs?

Freeze on b72b976. Extend E1 using the same raw sweep history, exclusions, original twelve-bar closing exit and costs. Use one predeclared price offset, without fitting. At the signal close estimate the E1 round-trip friction for unchanged price at normal cost. Request that much improvement versus the signal close, rounded away to the next valid tick. Both scenario runs use the same limit. Assess sensitivity to queue position with a one-tick and a two-tick penetration requirement.

Simulate a resting order over the next three five-minute bars only. Charge the limit price even on favorable gaps and two taker costs even for hypothetical passive entry. Misses contribute zero. No stop, funding schedule, book depth or portfolio simulation. Use net points per original opportunity and per simulated fill. Report baseline on retained and missed opportunities separately. Separate improvement on retained fills from the contribution of avoiding or missing trades.

Use the same historical months including partial December as E1. Require at least 30 fills, positive net points per opportunity and improvement versus immediate in every instrument, period, cost and penetration comparison. This is historical sensitivity analysis only. No routing change.

## Results · hold

Frozen at 052ae48. Run python3 -B price_improvement.py with the same standard input as sweep_timing.py (61,056 rows, SHA256 1d538f1622c6548cdc14966f09efb9d02d03459b4bbcd4df321070802ca29646). Regenerating E1 after sharing its loader produced byte-identical output.

All means are points. baseline and limit include every pair. base_kept and base_missed split the original entry by limit availability. per_fill covers simulated limit fills only. pricing measures changed fills versus immediate on retained trades divided by all pairs. selection subtracts the immediate results on missed trades divided by all pairs. Their sum is limit minus baseline to rounding. Never add cost or penetration scenarios.

One-tick penetration retained 1,592 of 2,908 complete sweeps. Across 32 comparisons pricing contributed positively in all 32, while missed trades reduced results in 20. Total net mean improved versus immediate in 20 and was positive in zero. A better fill cannot compensate reliably for which setups get filled. No execution change.
