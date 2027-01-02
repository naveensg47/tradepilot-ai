# Learning note: one price source for a whole screen

**The idea in one line:** the trade, its path and the chain are all priced by the same class, so they cannot disagree.

- **Single source of truth.** `OptionDesk.value` prices a new trade, every minute of it and every strike of the chain. A test
  checks that the last point of a path equals the booked result.
- **Columns instead of rows.** A day holds thousands of minutes. `{minutes: [], money: [], prices: []}` is far smaller than
  a list of objects that repeat their names.
- **Send the day once, cut it in the browser.** Playback is smooth without a request per step. The price: the answer holds the
  future, so one small file of pure functions decides what the clock lets through.
- **Booked and running.** Brokers keep *realised* and *unrealised* profit apart. Only the first is yours.
- **Reading a sold option.** You sell first and buy back later, so a falling price is good. The colour follows
  the trade, the percentage follows the price.

**Explore:** `PastOptions`, then `DayOptions.of`, then `lib/dayDesk.ts` and `Positions`.
**Try it:** play an expiry day to the end. Why does a call above the index end at zero?
Decision: [ADR-0213](../adr/0213-past-day-as-a-trading-screen.md).
