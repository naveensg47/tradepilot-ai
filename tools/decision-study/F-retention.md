# F4–F6 · Exit timing before the first target

[ADR 0182](../../docs/adr/0182-loss-retention.md) freezes two independent rules and four market comparisons. Use [E's private environment](E-accepted.md) with the designated owner. Run from this directory. Keep output local.

```sh
set -o pipefail
psql -XqAt -v ON_ERROR_STOP=1 -f accepted.sql | python3 -B retention.py
# One manual final assessment on 10 May 2027 UTC
psql -XqAt -v ON_ERROR_STOP=1 -v f_final=1 -f accepted.sql | python3 -B retention.py --final
```

SQL and Python both reject early assessment. The fixed intake covers 4 January through 2 May UTC. Closes on or after 10 May are unknown. No scheduler, persistent run counter or automatic promotion exists. Preserve the first complete assessment. The December report is exploratory.

F4 arms at half the distance to target one and exits after giving back half the best favorable close. F5 requires three consecutive complete five-minute closes, with two adverse steps ending underwater. The earliest possible interventions are after two and three bars respectively. Use the next open strictly before recorded closure, target or partial exit. Stop testing on a full bar touching the target or a gap opening through it. For the fractional entry bar only recorded events establish target timing. A missing candle anywhere needed for the matched comparison invalidates that pair.

Baseline points per unit use reported P&L after fees. Both paths apply modeled funding at full size through their respective exits, including the standard adverse fallback for missing settlement history. This approximates exposure after partial reductions. Simulated exits use the adjusted fill, modeled taker charges including GST on both legs and adverse exit spread and slippage. Changing venue basis, fill latency, actual fee tiers and intrabar sequencing can materially change the estimates. No later re-entry is simulated.

Each market sums unweighted points across known trades. Abstentions retain the baseline. For each changed trade draw uniformly from its feasible exit opens, including the rule's own exit. The draw holds entry, direction and market fixed and uses the realized opportunity window. It is a retrospective timing benchmark. Random delta is its expected improvement over the ledger. Both p-values use the penalized observed delta. Charge every unknown the largest absolute known baseline, alternative or difference on its decision day. Only known informative days count toward the minimum. See ADR 0182 for all gates. REVIEW authorizes no action.

December showed substantial missing price shifts. The protection rule did not beat average matched timing in either market. Deterioration sometimes reduced losses but could turn winners into losses. Neither warrants an execution change. Coverage of new fills will determine whether F6 can answer the question.
