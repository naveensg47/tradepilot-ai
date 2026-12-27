# Learning note: analysing your own trades (ADR-0160)

## Concepts

- **Fills are not trades.** One order can fill in many small steps, and one trade can have many orders.
  Keeping a running position and cutting whenever it returns to zero gives the trades back.
- **Check against a second source.** The results are computed from fills and compared with the money
  Delta booked in Asset History. Two independent routes to one number find mistakes that tests miss.
- **Compare, don't just count.** "Trades after a loss lost money" says nothing if all trades lost
  money. Each habit is compared with the trades that do not show it.
- **Is the gap real?** Single results jump around, so averages of a few trades differ by luck. The gap
  divided by its usual spread (Welch's t) says how surprising it is; under 2 the page says "could also
  be chance".
- **Only the past may explain a decision.** Whether a trade came "after a loss" uses trades that had
  already *ended* when it was opened, not every trade higher up in the list.

- **What-if by replay (ADR-0161).** The trades are played again in time order with other sizes. Order
  matters: a smaller loss today means a larger balance, and so a larger size, tomorrow.
- **A replay changes only what you change.** Entries stay the same, so it can show how much the size
  and number of trades cost, but not whether another trader or the autopilot would have done better.
- **Splitting a total between causes depends on their order.** Trades left out by the first rule
  cannot be saved again by the second, so later rules look smaller.

## Patterns

- **Reuse the real rule.** `RulesReplayer` calls the same `DisciplineRules` as the live autopilot. A
  copy would drift away the first time a rule changes.
- **Functional core, imperative shell.** Parser, `TradeRebuilder`, `HabitFinder` and
  `OwnTradesAnalyser` are pure functions; only the service and the repository touch time and data.
- **Keys from the server, words in the page.** The API sends `QUICK_RETURN`; `lib/ownTrades.ts` turns
  it into a sentence. Wording changes need no backend change.
- **Validate before saving.** The upload is analysed first and stored only if that works.

## Explore

1. In `TradeRebuilderTest`, read the test in which a file starts in the middle of a trade. Why is every
   later trade wrong too?
2. In `HabitFinder.mark`, find the queue of running trades. What would go wrong with only "the previous
   row"?
3. Change `QUICK` to 5 minutes and see which test fails.
4. In `RulesReplayerTest`, follow the test with a deposit by hand. Why does the last trade win more than
   the first one lost?
