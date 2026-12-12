# Trader feedback on AI calls (ADR-0046)

## What changed
Any AI read (a call or a "no trade") can get a thumbs up or down and a short note. The note is
shown to the AI at its next reads on that instrument and in the nightly review, which turns it
into lessons for the next day.

## Flow
```
PUT /api/v1/insights/calls/{id}/feedback      (CallFeedbackController)
  -> CallFeedbackService.give                 (checks the read exists, trims the note)
  -> JdbcCallFeedbackRepository.save          (upsert into call_feedback, V27)

Every own read:  RecentCalls.of(symbol) -> CallFeedbackService.forRead(symbol)
Nightly review:  DailyReviewService.review -> CallFeedbackService.forReview(start, now)
                 -> ReviewFacts.facts(..., traderNotes) and codeLessons(..., traderNotes)
```

## Concepts
- **Human in the loop without a gate**: the trader's view is advice in the prompt, not a rule
  in code, so it can shape judgement without making the autopilot stricter.
- **Upsert** (`INSERT ... ON CONFLICT DO UPDATE`): one row per read, changing your mind
  overwrites it, `created_at` keeps the first time.
- **Fail soft**: if feedback cannot be read, the read and the review carry on without it
  (logged at WARN).
- **ObjectProvider**: `RecentCalls` takes optional collaborators, so tests and slim contexts work
  without them.

## How to explore
1. Give feedback in Postman (AI Insights > Give feedback on a call), using a `decisionId` from
   the scorecard.
2. Watch the log: `Trader feedback on read #...`.
3. At the next read on that instrument, the brief (stored on the decision) contains "the
   trader's own feedback on your recent reads".
4. Run `POST /api/v1/insights/daily-review/run` and look for the feedback in `facts`.
