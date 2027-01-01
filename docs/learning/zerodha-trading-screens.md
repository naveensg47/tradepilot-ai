# Learning note: screens before the broker is connected

**The idea in one line:** agree on the answers first, then two people can build both sides at once.

- **Contract first.** The screens and the trade finder were built side by side. The names in
  `api/indexesTypes.ts` were fixed first, so the pages were ready before the trades existed.
- **One hook per answer.** `hooks/useIndexes.ts` gives each question one query key. Home and Charts share
  one request, so they can never show two different Nifty prices.
- **State in the address.** `useIndexMarket` keeps the chosen index in `?market=`. Reload and links work.
- **Cache-aside.** `IndexBreadth` asks the feed only when somebody looks and the last answer is older than a
  minute. If that fails, the old answer stays and carries its own time.
- **Check a feed against itself.** Yahoo's `previousClose` for sector indexes was a day old, while
  `fulldayChangePercent` matched the daily candles. A test with both numbers keeps that choice.
- **Pure functions for meaning.** `dayRead`, `oneBet` and `optionCost` in `lib/indexes.ts` know nothing of
  React, so their tests are one line each.

**Explore:** `lib/indexes.ts` and its test, then `IndexChartsPage`, then `IndexBreadth`.
**Try it:** in Options, choose a call far above the price. It is cheap; how many usual days' moves does it need?
Decision: [ADR-0199](../adr/0199-zerodha-trading-screens.md).
