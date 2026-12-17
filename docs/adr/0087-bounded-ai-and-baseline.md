# ADR-0087: Bounded AI and the code baseline

**Status:** Accepted (2026-12-17; roadmap item R16, scoped from the requirement document's short
description because the Phase 6 file it cites is not available)

## Context
R16, "Bounded AI and experiments": structured enter/wait/reject, budgets, versioned prompts,
decision latency, and a comparison with a shadow baseline. Acceptance: invalid or late output
cannot execute, and there are no silent risk changes. Naveen turned down shadow *trading* on
2026-12-14, so the baseline here is a measurement, not a second set of orders.

Most of the bounds already exist. This ADR writes them down in one place, pins the one that had no
test, and adds the missing comparison.

## Decision
1. **The bounds, and where each is enforced.**

   | Bound | Where |
   | --- | --- |
   | Structured answer: enter, wait (ready trades armed) or reject | `SetupJudgement`; `AiStance.of` names the three |
   | Invalid answer cannot trade | `SetupJudgement`, `AiTradePlan`, `ReadyTrade` refuse inconsistent fields; `ClaudeSetupJudge` turns any parse failure into `Unavailable` (skip `AI_UNAVAILABLE`); code re-checks side, distance and reward before a signal |
   | Late answer cannot trade | `PreTradeGate` vetoes `STALE_DECISION` when more than `max-decision-age` (60 s) has passed since the candle close, which includes the AI's own time; a close seen late is not read at all (ADR-0081) |
   | No silent risk change | The AI's answer types hold no risk, size, leverage or quantity field; code sizes every trade (ADR-0014). New `AiCannotSetRiskTest` fails if such a field is ever added |
   | Budget | `DailyAiBudget`, $5 a day with $2 for the stronger model (ADR-0047); over budget means no read |
   | Versioned prompts | `analysis_run.prompt_version` on every decision (for example `setup-judge-v10`) |
   | Decision latency | `analysis_run.ai_latency_ms`; per-close timings in the close trace (ADR-0082) |

2. **AI against the code baseline.** `GET /api/v1/reports/ai-baseline?days=7` (1 to 30). On every
   close the AI gave a valid verdict on, it puts the AI's stance next to the setup the price action
   reader saw by itself (already stored with each decision, ADR-0035), and reports:
   - stances (enter, wait, reject) and closes where the AI gave no usable answer;
   - agreement: both on the same side, opposite sides, AI only, code only while the AI waited,
     code only while the AI passed, neither;
   - the AI's entries scored by the paper tracker, and the code's setups replayed on the stored
     candles of the same size: entry at the close, its stop, its target or 2R on a clear path, no
     fees, at most 24 candles, a candle touching both counts the stop. An unfinished or invalid
     setup is counted but not scored;
   - AI answer time (median, 90th percentile, slowest) and closes per prompt version.
   The assumptions are sent with every report. Shared reads like the scorecard; no account data.
3. **No change to trading.** No new table, no migration, nothing in the trading path reads the
   report.

## Consequences
- Naveen can see whether the AI adds anything over the code's own reading before deciding to
  change prompts, models or rules; the numbers are hindsight on stored candles, not a promise.
- The AI-only and code-only counts show where they disagree, which is where prompt changes should
  be tested.

## Alternatives considered
- **Shadow orders for the baseline.** Rejected: Naveen declined shadow mode, and a replay on stored
  candles answers the same question without orders.
- **A new `ai_stance` column.** Not needed: the stance follows from the stored verdict.
- **Score the baseline with fees.** Left out to match the paper tracker (R09 left paper fees to the
  owner); the comparison is like for like.
