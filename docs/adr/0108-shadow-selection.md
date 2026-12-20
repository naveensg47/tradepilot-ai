# 0108 · Prospective shadow selection and paper filter

Proposed. V61 adds a nullable JSON selection to the shared forward ledger. The capture statement writes prediction and selection together, once, before entry. Old observations stay unranked and can supply training observations. Older writers leave nulls, which block complete coverage. Deploy the migration before the new reader. Roll back the application without dropping evidence.

## Research policy v1

For each instrument and five-minute entry use only v1 observations from the preceding 30 days resolved by the decision cutoff. Group by regime, role and side. Rank eligible candidates by historical mean stressed net points, preferring sweep on ties. Require 30 examples, positive stressed mean, prior directional room covering the frozen target and estimated friction, and no fragile breakout or conflicting verdict. Absent AI is distinct from an explicit decline. A decline on a sweep can only enter the ADR 0105 recheck path. History includes flat outcomes for unsuccessful rechecks and excludes missing results. This is a research hypothesis, with overlapping training samples. It does not estimate win probability.

Without an eligible entry, retain a range-edge watch when available. Watch the confirmation candle for a wick beyond the frozen level and a directional close back inside. Watches stay flat even on confirmation. The existing collector resolves rechecks from the next three captured reads and original adverse wick and spent-target checks. The queue shows planned windows, not continuous intrabar validity. Display the most recent twelve relevant forecasts and resolutions including missed entries. Never issue a second LLM request, modify settings, send an order or bypass a risk check.

## Comparisons and decisions

Champion means the fixed technical sweep benchmark, not the account's production policy. Compare v1 selections to the same entry's benchmark result using ADR 0107 windows. Drop gaps from both sides. Evaluate each period again every twelfth observation by fixed scheduled time, including flat rows. For each cohort require the application pair and change floors, positive challenger totals above benchmark at both costs and no worse base drawdown. Require full scheduled coverage and non-declining overall mean. Missing slots can include pre-deployment data. Continuous-market coverage is intentionally strict. A passing screen can only request an independent ADR 0106 sealed study.

The paper filter considers closed five-minute signals linked to the same source, symbol, candle and authenticated user's allowed PAPER check by activation. Require activation in the original entry slot. Keep only immediate same-direction picks and assign zero to others, including delayed entries. Use the same denominator and ADR 0102 cost estimates in R. Require at least the change floor in retained signals, positive stressed filter mean and base improvement over all eligible signals. This measures a filter on observed paper signals. It cannot simulate missing fills, prove delayed-entry returns or estimate portfolio P&L.

Private learning drafts reuse ADR 0088. Accepting a proposal records intent only. The sealed study, deployment approval and rollback process remain separate. This screen never changes live selection.
