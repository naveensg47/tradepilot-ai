# ADR-0058: Weekly "what if" report, on Telegram and in the nightly review

**Status:** Accepted (2026-12-14; delivers ADR-0020 section 5 and Phase 4 "debrief and what-if on Telegram")

## Context
ADR-0020 planned a weekly "what if" report: replay the week's decisions under other rules to see
which settings would have earned more. Since ADR-0036 the AI writes its own entry, stop and
targets for every call, and the signal tracker follows each call to its end whether it was traded
or not (the scorecard). So every call already has a result, and no simulated broker is needed.
Naveen wants the autopilot to keep improving trade results, and alerts and the nightly review
already reach him on Telegram.

## Decision
1. **Replay in R.** `signal.whatif.WhatIfCalculator` (pure) takes the period's finished calls
   (won, lost or flat; missed entries do not count) and scores them in R (result in points divided
   by the planned risk), so Bitcoin and gold add up fairly. Scenarios:
   - every call; only what the autopilot traded; only calls it did not trade (from `trade` and
     fired `ready_trade` rows);
   - conviction 4-5 against 1-3; each instrument; buys against sells; four sessions by the call's
     time (Asia, London, New York, late night, labelled in IST);
   - two exit rules, marked **estimate**: everything closed at Target 1 when reached, and
     everything held for Target 2 (0 R when only Target 1 was reached, since the stop is at the
     entry by then).
   Each scenario reports calls, win rate, total and average R, and the deepest drawdown in R.
2. **Findings only with enough data.** A comparison is reported when both sides have at least
   `tradepilot.what-if.min-calls` (8) finished calls and the averages differ by 0.15 R or more.
   At most five, in plain words ("Conviction 4-5 only averaged +0.40 R a call over 12 calls,
   against -0.20 R for conviction 1-3 only (9 calls)"). Otherwise the report says there is too
   little data. **Nothing changes by itself**: findings are proposals.
3. **The nightly review reads the findings** of the last 14 days (`review-days`) through the
   `ReviewPatterns` port, under "Patterns over the last two weeks of calls", so the AI can turn
   strong patterns into the lessons it sees on every read. No extra AI call.
4. **Telegram:** a new alert type `whatIf` (on by default, switchable in Settings › Alerts) sends
   the 7-day report every Sunday at 20:00 IST. New commands `/debrief` (latest morning report)
   and `/whatif` (the 7-day report now).
5. **API and app:** `GET /api/v1/reports/what-if?days=7|14|30` and a "What if" section on the
   Reports page.

## Alternatives considered
- **Replay through the backtest's simulated broker** (as ADR-0020 planned): needed before the
  tracker followed every call; now it would repeat the same work and could disagree with the
  scorecard.
- **Points instead of R:** a 200-point Bitcoin move and an 8-point gold move are not comparable;
  R is.
- **Apply the best rule automatically:** small weekly samples overfit easily. Findings feed the
  review and the trader; changing rules stays a decision.
- **A separate `what_if_report` table:** the report is cheap to compute from stored calls at any
  time, so storing it adds nothing yet.

## Consequences
- The exit-rule numbers are estimates from the highest target reached, not tick-by-tick replays.
- Calls are the autopilot's shared market reads, so the report is the same for every account.
- `notification` now depends on `signal` (for the reports); `signal` reads `trade` and
  `ready_trade` (owned by execution) in one read-only query.
