# Learning note: measuring predictions, not just trades

## Concepts
- **Prediction vs execution.** A call can be right even when the exchange never filled it. Scoring
  the plan (the signal tracker's paper result) separates "was the analysis good?" from "did the
  order go through?".
- **Win rate needs a denominator.** Only finished calls with a result count; a missed entry is
  neither a win nor a loss.
- **Points from R.** The tracker stores results in R (multiples of the risk). Multiplying by the
  stop distance gives points, including the half banked at TP1.

## Patterns
- **Read model**: `Scorecard`, `ScoreLine` and `Prediction` are built on demand from existing rows;
  no new table, no duplicated state.
- **Pure aggregation** (`ScoreLine.of`) is unit-tested on hand-made calls.

## Explore it yourself
- `GET /api/v1/insights/scorecard?days=7` in Postman ("Insights / Prediction scorecard").
- `ScorecardServiceTest` shows how each tracker state maps to WIN, LOSS, MISSED or LIVE.
