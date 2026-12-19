# 0091 · Evidence for adaptive strategy selection

Proposed · 17 December 2026

## Objective and boundary

Evaluate sustainable net outcomes under controlled risk across Gold and Bitcoin. Winning percentage alone cannot justify a change. Keep approved strategy selection in the adopted playbook (ADR-0032), retain owner overrides, and keep unvalidated challengers in research. Never route research outcomes to orders or strategy adoption. No order gateway, schema, leverage, risk or execution settings change here.

## Decision and data flow

1. CandleCloseWatcher and DecisionPipeline establish timeframe, timeliness and uniqueness. A late base close or early own-read return may have no analysis row. Unique stored rows cannot establish unique provider calls when concurrent requests race before storage.
2. Market hours, quiet periods, indicator warmup and RegimeClassifier determine available context. The existing classifier uses shock cooling and trend persistence. The existing adopted strategy and playbook gate consider market slot, direction, setup prechecks and higher timeframe context. Code rejection can route to an own read.
3. AiLedRead checks coverage, cadence, opening and event exceptions and remaining budget. In the own-read-only route notNow is checked before retrieving more context and again before the model call. This repeated check can see a changed budget. It does not itself prove repeated inference. Preserve it until request-level traces establish avoidable work.
4. Judge and SetupEvaluator validate responses, geometry, stop bounds, targets and cost floors. A source decision may produce an immediate signal and/or multiple waiting ideas. ReadyTradeBook handles cancellation, nearby-level replacement, capacity, expiry, stop-first and chase. ReadyTradeFirer re-evaluates the triggered plan. Fired is a lifecycle event, separate from a signal, an order or a fill.
5. PreTradeCheckRunner scopes the account, checks discipline and readiness, stores vetoes once per decision and user, and separates paper from exchange routing. BracketOrderPlacer requires ownership and synchronization, unique reservation, valid price alignment and the final entry fence. The exchange receipt, fill, management and reconciliation are separate later events. A missing trade record is insufficient to classify an execution failure.

## Offline challenger

RetestStudy takes a frozen list of versioned research rules. Select a single matching symbol, side and playbook slot after consecutive stable closed minutes. Reject unknown, chaotic, countertrend or conflicting candidates. RegimeLabeller receives only the prefix through the confirmation. Clearance must match the plan and observation time. Clearance is an external research input and cannot confer trading permission.

The baseline is the recorded skip. A challenger can consider the next open after the ADR-0090 observation. Account for market fill cost, check the gap and remaining TP1 room, keep the original structural stop and use the configured target from the revised entry. Reject excessive estimated per-unit loss and insufficient net R. FastSimulator applies ADR-0067 research fills, stop precedence, supplied funding and time limits. A missing next open or truncated trade remains unscored. A gap through a stop may exceed estimated loss. The current experiment uses plan ATR and isolated plans. It cannot reconstruct a portfolio, validate a risk snapshot's provenance or infer historical approval from current settings.

## Promotion criteria still required

For any future comparison freeze candidate fingerprints, instrument, direction, session, timeframe, data provenance, costs and risk snapshots before opening a sealed chronological window. Preserve ADR-0030 holdouts. Keep training, recent monitoring and out-of-sample reports separate. Require adequate independent samples and persistent superiority across regimes and cost stresses before considering a change. Reuse the existing search and adoption records. Automatic promotion is excluded.

Measure conversion with original opportunities as denominator, unresolved cases separately, win rate, expectancy after costs, profit factor, average win and loss, drawdown and risk-adjusted returns. Include decision latency, execution slippage and rejected alternatives. Prevent simultaneous conflicting exposure and aggregate capital overcommitment before portfolio simulation. Only owner-approved versions may become eligible for active switching.
