# Learning note: one slow job can stop all the others

**What happened.** The app asked the AI for an opinion on a new trade. While it waited, nothing watched
the trade. Each part worked and had tests; the fault was only in how they shared a thread.

**The concept.** `@Scheduled(fixedDelay = ...)` says *when* a job runs, not *where*. With
`spring.threads.virtual.enabled=true`, Spring uses `SimpleAsyncTaskScheduler`. It starts cron and
fixed-rate jobs on a new thread each, but runs fixed-delay jobs on one scheduler thread, in turn. This is
called head-of-line blocking: everybody waits for the slowest in front.

**The pattern.** *Bulkhead*, after the walls that keep one leak from sinking a ship: work that waits for
outsiders gets its own threads, so it can only hold up its own kind.

**How to explore**
1. Read `SlowJobsConfiguration` and `SlowJobsTest`.
2. In the log, the name in square brackets is the thread: `scheduling-…` watches trades, `slow-job-…`
   waits for others.
3. Remove `scheduler = SlowJobs.SCHEDULER` from one job and run `SlowJobsTest`.

Why we chose this: [ADR-0201](../adr/0201-slow-jobs-on-their-own-threads.md).
