# Learning note: stress tests

**The idea in one line:** do not ask what usually happens, ask what the worst known days would have done.

- **Averages hide tails.** A strategy can win most months and lose a year's gain in one afternoon. Banks run the same
  kind of test on their books and call it a *historical stress test*.
- **Real days, not invented ones.** Real crashes have halts, gaps and wild turns nobody would think of drawing.
- **Cut the day where the trader does.** The same crash is one day or half of two, depending on the time zone. See
  `HardDayFinder.measure`.
- **Small data belongs in the repository.** The feed forgets, so 28,000 minutes come with the app as one packed file,
  with the script that made it. Anyone can check where the numbers come from.
- **Stamped with the start or the end?** The source names a minute by its end, the app by its start. Off by one means
  seeing a minute into the future, the classic bug of backtests.
- **Load only the window.** `PastMarketLoader.load(…, until, …)` reads a stretch around an old day instead of everything
  since.

**Explore:** `HardDay`, `HardDayFinder`, `HardDayArchive`, then `lib/hardDays.ts` for the daily limit.
**Try it:** add a day to `stories.csv`, run the script, and see it on the page.
Decision: [ADR-0204](../adr/0204-worst-day-test.md).
