# Learning note: replaying a day without cheating

**The idea in one line:** give the live code a false clock, and prices that obey it.

- **Look-ahead bias.** The commonest mistake in testing trading ideas is using a price nobody had yet. It is rarely
  on purpose: a five minute candle that is still open already holds its final close in the data.
- **Time as a dependency.** `PaperTrader` asks a `Clock`, never `Instant.now()`. So `ReplayClock` can walk it through a
  past day, and the live rules need no copy.
- **Hide data at the source.** `PastTape` refuses to hand out minutes that were not complete. One guard there is safer than
  a check in every rule.
- **Test the leak itself.** `IndexPastDaysTest` changes the prices after noon and expects the noon question to stay the
  same, word for word.
- **Strategy pattern.** `DayReplayer` has one implementation for indexes and one for futures; service, API and page
  know only the interface.
- **Store facts, derive the rest.** The AI's answers cost money and are stored. The trades follow from them and are
  worked out again, so a fixed bug also fixes old days.

**Explore:** `PastTape`, then `IndexPastDays`, then `PastDayAi`, then `lib/pastDay.ts` on the screen.
**Try it:** in a test, let `PastTape` also hand out the running minute. Which test fails first?
Decision: [ADR-0200](../adr/0200-trade-a-past-day.md).
