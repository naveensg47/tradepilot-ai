# 0176 — Measure entry delay and rejected trades before changing execution

Proposed for review. No migration, model calls, settings changes or order authority.

## Decision

Extend the private offline decision study. Keep the scheduled read and triggered plan separate. The decision audit already measures signal drift and the forward review already times checks. Here the new measurements are the signed fraction of a move consumed from close or trigger, model and total elapsed time, and identical post-decision price windows for actual gate outcomes. Exclude strategy entries and retries.

Use stored real-market candles for the same first-target replay of both accepted and blocked ideas. Keep score-only vetoes separate from other vetoes. A vetoed idea cannot have an observed fill. Respect every actual gate. Apply the ADR 0067 execution assumptions documented in the [study](../../tools/decision-study/entry-evidence.md). Investigate delay only in conjunction with direction relative to the 50-day average. Evaluate notice before an existing plan fires without introducing a squeeze entry or another breakout trade.

## Limits

A later simulation can appear better solely by trading less. A payoff threshold can reject every trade. Neither is evidence of a deployable policy. Require fresh testnet days after fees and independent review. Pre-register 31 December 2026 at 00:00 India time as the prospective boundary. No retrospective results authorize changes.
