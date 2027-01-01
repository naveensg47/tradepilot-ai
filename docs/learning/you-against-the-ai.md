# Learning note: a fair contest without server state

**The idea in one line:** send the whole list of orders each time, and let the server work everything out again.

- **Stateless server, event list.** The orders are the only truth; trades follow from them. Closing a trade changes one
  order and sends the list again. Nothing can get out of step, and any server could answer. This is a small
  form of *event sourcing*.
- **Blind test.** Nobody may know which day it is, and the others' trades stay hidden until the end. Otherwise the
  comparison measures memory or copying.
- **Hide in one place.** The answer holds the future too. `lib/pastDay.ts` alone decides what the clock lets through, so
  there is one set of functions to test.
- **Unique constraint as a rule.** "Only the first result counts" is `UNIQUE (user_id, market, day)` with `ON CONFLICT DO
  NOTHING`. Two fast clicks cannot break it.
- **Small samples.** With one day each, the winner is mostly chance. The page says so until 20 days.

**Explore:** `lib/hiddenDay.ts`, then `HiddenDayGame`, then `PastDayGames` and `FuturesDesk.own`.
**Try it:** play one day twice in a test with the same orders. Why must both results be equal?
Decision: [ADR-0203](../adr/0203-you-against-the-ai.md).
