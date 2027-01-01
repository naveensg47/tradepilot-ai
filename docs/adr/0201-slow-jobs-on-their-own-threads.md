# ADR-0201: Jobs that wait for outside answers get their own threads

**Status:** Accepted (2027-01-01).

## Context
The whole app was run against a stand-in Delta before the reopening of 4 January 2027. A gold trade
reached its target while the stand-in AI took 60 seconds to answer. The app noticed three minutes later.

The app runs on virtual threads. Spring's scheduler then starts jobs with a cron time on a new thread
each, but runs **all jobs with a fixed delay one after another on a single thread**. On that thread were:

- jobs that protect money: the trade manager (every 2 s: stop, targets, trailing), the comparison with
  Delta (every 20 s), the price watchdog (every second) and the daily limits;
- jobs that wait for others: the AI's opinion on a new trade and its review of a closed one (up to 90 s
  per try, three tries), five news and price sites (10 s per request) and Telegram.

So just after a strategy trade opened, the app asked the AI for an opinion and did not watch that trade
until the answer came. Delta's own stop and target stayed active, but they sit a little further out, and
the sale of a part at target 1, the move of the stop to the entry and the trailing stop had to wait.

## Decision
1. **A second scheduler, `slowJobScheduler`, with eight threads** for jobs that wait for the AI, a news
   site, Telegram or a long load of candles. A job names it in `@Scheduled(scheduler = ...)`.
2. **The jobs about orders and prices stay together on the first thread.** They still run one after
   another, as in all tests so far, so they get no new ways to cross each other.
3. **A test lists the jobs that may share the trade thread.** A new job with a fixed delay fails it until
   someone decides where the job belongs.

## Alternatives considered
- **A pool for all jobs.** Simpler, but the trade manager and the comparison with Delta would begin to
  run at the same moment. That needs a study of its own, not a change two days before a test starts.
- **Shorter time limits for the AI.** Good answers sometimes take a minute, and 20 seconds without a
  watch would still be too long.
- **A cron time instead of a fixed delay.** It would also move the job to its own thread, but by a side
  effect that nobody would notice when changing it back.

## Consequences
- Slow answers delay only opinions, reviews, headlines and alerts.
- A slow answer from Delta itself can still hold up the trade thread, as before.
- Eight more threads, mostly asleep.
