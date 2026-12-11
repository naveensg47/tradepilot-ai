# Nightly review and morning report (ADR-0043)

## What it does
Every morning at 06:30 (India time) the autopilot looks back at yesterday:

1. Collects every call it made, how each ended, and why the other reads made no trade.
2. Asks the AI once for a short summary and 3-5 lessons.
3. Stores them (`daily_review`) and logs the **morning report**:

```
Yesterday (Fri Dec 11): 6 calls, 3 won, 2 lost, 1 missed, net +14.5 points. TP1 reached 3 times, TP2 1, TP3 0.
Gold rallies from the 3,680 area paid; two shorts against the rally stopped out.
Lessons for today:
1. Longs from a reclaimed level worked; keep taking them.
2. Shorts against a rising 1h trend failed twice; wait for a lower high first.
...
```

4. Shows those lessons to the AI at every read that day, under its recent track record.

## Concepts
- **Feedback loop without fixed rules**: the AI is not given a strategy; it is given its own
  results and its own conclusions, and decides each read with them in mind.
- **Port and adapter**: `ReviewWriter` (analysis module) is the port; `ClaudeReviewWriter` is the
  Claude adapter. The signal module only knows the port, so the review works (with code-written
  notes) even with no AI key.
- **Cost guard shared**: the review uses the same `DailyAiBudget` as the market reads, and its
  tokens are stored so the cap holds after a restart (`JdbcAiSpendHistory` adds both tables).
- **Idempotent job**: one row per day (`UNIQUE review_date`); the job skips a day already written,
  so the start-up catch-up and the 06:30 run never double up.
- **Time zones**: "yesterday" is a calendar day in the trader's zone, turned into a UTC window
  (Dec 11 India = Dec 10 18:30 to Dec 11 18:30 UTC).

## How to explore
- `DailyReviewService.review` and the pure text builder `ReviewFacts` (unit-tested).
- `DailyReviewServiceTest` for the time-zone window, AI and no-AI paths.
- Postman: Insights > "Daily review (morning report)" and "Daily review run now".
- Log line `Morning report for 2026-12-11:` after start-up or 06:30.
