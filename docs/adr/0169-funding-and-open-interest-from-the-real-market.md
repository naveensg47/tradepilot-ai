# ADR-0169: Funding and open interest come from the real market

**Status:** Accepted (2026-12-28)

## Context
On 28 December the app said "Checklist score too low" for a gold sell that scored 47 with the minimum at 50.
Its open interest check had failed, as it had on **every one of the 144 trade ideas** since 11 December.

The candles, order book and trades the AI reads come from the real market (ADR-0034, ADR-0047, ADR-0079), but
funding and open interest were still read from the exchange that gets the orders. On the testnet the 6-hour change
of open interest is always `0.0000`, so "new money backs the move" could never pass: every idea lost 10 points for
something nobody had measured. The AI's prompt got the same testnet figures.

With the real market's history the check would have passed for 35 of the 144 ideas, this one included (57, not 47).

## Decision
1. **Read funding and open interest from the real market**, through a new port `RealMarketStatsSource`
   (`DeltaRealMarketStats`: the public ticker of the history host, no key). Orders still go where they went.
2. **A change of exactly zero is "not measured"**: the item drops out of the score, as it does when it is missing.
3. When the real market cannot be read, both items drop out. The testnet's figures are not a stand-in.
4. `ExchangeGateway.getDerivativesStats` is removed; nothing else used it.
5. "Fix first" on the Autopilot page counts the ideas and names every reason that ties for the most common one.
   This idea was also stopped by a price pause, which the page left out.

## Alternatives
- **Only treat zero as unmeasured.** Smaller, but the AI would go on reading the testnet's funding and open interest.
- **Lower the weights or the default minimum score.** Hides the fault. The minimum is the trader's own setting.

## Consequences
- Scores can rise by up to 10 points, and never fall because of open interest. Older scores are not recalculated.
- An idea the AI is at least 4 of 5 sure of can now reach 75 points, and so the full-size grade (ADR-0064), a little
  more often. 6 of the last 144 ideas had that conviction.
- Funding is now the real market's too, so a crowded market can fail that check; the testnet's hardly ever did.
- The score itself has not told winners from losers so far: on 64 closed trades, those under 50 won 10 of 17 and
  those at 50 or more 21 of 47. That is too few trades to change the checks on.
