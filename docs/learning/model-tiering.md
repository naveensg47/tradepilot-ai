# Stronger model at key moments (ADR-0045)

## Idea
Pay more for thinking only when it matters. Most reads are quiet; a few (news, breakouts) decide
the day. So:

| Read | Model | Effort | Price per million tokens (in / out) |
|---|---|---|---|
| Routine | claude-opus-5-5 | medium | $4 / $20 |
| Key moment | claude-fable-5-2 | high | $8 / $40 |

Key moment = high-impact event within 30 minutes, a breakout candidate, or a candle at least 1.5
average ranges tall (`KeyMoment`).

## Budget maths
$5 a day. The stronger model may use at most 40% ($2). At about $0.15-0.20 a strong read that is
10-13 key moments a day; the usual model keeps at least $3 (about 75 routine reads at 4 cents).

## Concepts
- **Model tiering / routing**: choose the model per request from cheap signals you already have
  (calendar, candle size, setup type), not from another AI call.
- **Budget partition**: one global cap plus a sub-cap for the expensive tier, so it can never
  starve the routine work.
- **Price by who answered**: server-side fallbacks can answer with another model; the budget
  prices each answer by the `model` field the API returns, not by what was asked.
- **Graceful degradation**: strong tier unavailable -> same read on the usual tier.

## How to explore
- `KeyMomentTest`, `DailyAiBudgetTest` (share and restart), `ClaudeSetupJudgeTest`
  (`keyMomentsGoToTheStrongerModelAtItsEffort`).
- Log lines: `Key moment on XAUTUSD (news: US CPI at 13:30 UTC): asking the stronger model ...`
  and `AI call cost $0.18 (claude-fable-5-2); today ...`.
- `tradepilot.analysis.ai.strong.enabled: false` to compare days without it.
