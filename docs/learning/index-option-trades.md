# Learning note: testing a rule without fooling yourself

**The idea in one line:** a paper record is only worth something if each trade could really have been taken.

- **Never open late.** `PaperTrader` ignores a signal older than 4 minutes and prices older than 3. Opening a
  trade afterwards, when the move is known, is the easiest way to a beautiful and useless record.
- **Close late on purpose.** A laptop sleeps. When the app wakes up it ends old trades from the minute
  candles of that time, not at today's price. `endsATradeThatRanOutWhileTheAppWasOff` plays this.
- **The same rule twice.** The rule was first written in Python for the study, then in Java for the app. Both
  were run over the same four days and agreed on the number of trades and nearly on the money. Differences
  would have meant that the tested rule is not the one that runs.
- **Estimate, and say so.** Without real option prices the app uses Black-Scholes: index price, strike, time
  and how much the market is expected to move (India VIX). A day's time is worth more than a night's.
- **A spread caps the loss.** Selling one option and buying another further out means the second pays once the
  first goes badly wrong. `neverLosesMoreThanItSaid` crashes the market to prove it.
- **Costs in two places.** The gap between buying and selling prices is in the fill price; fees and taxes are a
  separate number, so you can see what trading often costs.

**Explore:** `DayPush` (the signal), `OptionDesk` (which options), `PaperTrader` (time and order of things),
`OptionCosts`. Decision: [ADR-0198](../adr/0198-index-option-paper-trades.md).
