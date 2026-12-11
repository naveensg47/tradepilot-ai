# ADR-0042: Nightly review: the AI writes yesterday's lessons and a morning report

**Status:** Accepted (2026-12-11; finishes the daily debrief of ADR-0015, feeds ADR-0037)

## Context
Naveen wants the autopilot's market intelligence to improve every day, with no fixed strategy:
history must calibrate and feed back, never gate trades. ADR-0037 already shows the AI its last 7
days of calls (numbers and latest results) at every read. Missing: someone actually *thinking*
about yesterday (why calls lost, which conditions worked, why reads were skipped) and a short
report Naveen can read in the morning. ADR-0015 planned this as the daily debrief.

## Decision
1. **When.** `DailyReviewJob` runs at 06:30 in the trader's time zone (`tradepilot.review.cron`,
   `zone` Asia/Kolkata), and once at start-up when yesterday's review is missing. "Yesterday" is a
   calendar day in that zone.
2. **Facts.** `DailyReviewService` gathers the day's calls from the scorecard (ADR-0036): totals
   per instrument, by direction and setup, each call (time, side, setup, conviction, stop and TP1
   distance, result, points, best move), the count of reads per outcome or skip reason, and the
   previous review's lessons (so the AI can say whether they held).
3. **One AI call.** `ClaudeReviewWriter` (prompt `daily-review-v1`, structured output) returns a
   2-3 sentence plain summary and 3-5 concrete lessons. It goes through the same `DailyAiBudget`,
   so it fits the $5/day cap; its tokens are stored and `JdbcAiSpendHistory` counts them after a
   restart.
4. **Without the AI** (no key, budget used up, failure) the code writes plain notes from the
   numbers (results by direction and setup, the most common skip reason), marked as such.
5. **Stored** in `daily_review` (Flyway V26), one row per day; a rerun replaces it.
6. **Fed back.** `RecentCalls` adds the latest review's lessons to every AI read brief
   (`feed-lessons`), next to the 7-day record. Lessons inform; they never block a trade.
7. **Morning report.** Plain text stored with the review, logged at INFO, and served by
   `GET /api/v1/insights/daily-review[?date=]`; `POST /api/v1/insights/daily-review/run[?date=]`
   writes one now. The app's card is a frontend follow-up.

## Alternatives
- **Re-tune rule versions by replay each night** (the earlier nightly-loop plan): superseded by
  Naveen's no-fixed-strategy decision; there is no single rule set to re-tune.
- **Let the AI change settings itself** (risk, filters): powerful but risky without weeks of
  evidence; lessons in the prompt are reversible and visible.
- **Push the report to Telegram or email**: needs credentials and a channel choice from Naveen;
  the API and log come first, a push can be added on top.
- **Review every few hours**: more AI calls for little extra; one call a day costs cents.

## Consequences
- The AI starts each day with its own written lessons, so it can adapt without hard rules.
- Lessons can be wrong on a small sample; the prompt tells the AI to say what to watch rather than
  invent patterns when there are few finished calls.
- One extra AI call a day (a few cents) inside the same cap.
