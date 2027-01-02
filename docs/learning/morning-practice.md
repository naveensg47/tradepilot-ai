# Learning note: a daily habit in the app

**The idea in one line:** store the choice, work out everything else.

- **Derived state.** The table holds only which day was picked. Whether the round is finished, its stars and the row of
  days are worked out from it and from the stored game. Nothing can get out of step.
- **Lazy instead of scheduled.** A job at 6:00 would have to know every user and could fail unseen. Picking on the first
  tap needs no job.
- **Idempotent POST.** Starting twice gives the same round: `UNIQUE (user, account, day)` and `ON CONFLICT DO NOTHING`, then
  read back. Two tabs cannot get two days.
- **Whose midnight?** A day is a day in India, not in UTC. The test runs at 19:00 UTC on a Monday, when it is Tuesday in
  India.
- **Rewards shape behaviour.** Ask what the laziest way to a star is, and close it.

**Explore:** `PracticeRounds`, then `lib/practice.ts` and `PracticeCard`.
**Try it:** change `row` so one missed weekday a week is forgiven. Which test fails first?
Decision: [ADR-0205](../adr/0205-morning-practice.md).
