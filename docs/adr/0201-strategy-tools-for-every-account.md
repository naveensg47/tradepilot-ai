# ADR-0201: The same strategy tools for every broker account, and a strategy league

**Status:** Accepted (2027-01-01; asked for by Naveen, the league proposed by Claude).

## Context
Delta had a Strategies page, a search on past prices, checks and adopting. Zerodha had one fixed rule per
trade type and no way to look for a better one. Naveen wants every account to have all of it.

Two lessons from Delta shape the design. Strategies that passed our older checks faded in the first month, and
counted over all tries, no past search beat luck (ADR-0150). So finding a strategy is the easy part; knowing
whether it is any good takes trades it has not seen.

## Decision
1. **A new module, `workshop`, knows no broker.** An account plugs in by implementing `StrategyAccount`: its markets, its
   own rules, what to try, and how a strategy would have traded since a date. Search, checks, adopting, league,
   API (`/api/v1/accounts/{account}`) and both pages then work for it.
2. **Zerodha is the first** (`ZerodhaStrategies`): Nifty 50 and Sensex, for scalp, intraday and swing. It tries 5,616
   combinations of entry, option play, stop, target and time, at the charges of ADR-0198, in under a minute and
   without AI.
3. **The same five checks as Delta**, on newer prices that played no part in choosing: enough trades, profit, steady over
   time, higher costs, and better than luck over every combination tried. `LuckTest` moved to `common` so both share it.
4. **Adopting replaces the account's own rule** in one market and trade type, on paper only. A strategy that lost on
   newer prices is refused. Others may be used with their failed checks in view. One tap goes back.
5. **The league** (idea 3). Every strategy gets equal paper money and trades only on prices after it joined.
   Below 30 trades it is "too early to say". After that, one in profit moves up, and one without profit leaves, unless it
   is in use. "Proven" also needs the luck check, counted over all members, including those that left.
   League trades are stored once and never worked out again.
6. **Delta joins the league read-only** (`DeltaLeague`). Its search, adopting and trading stay as they are. The league
   places no order and changes no strategy in use.
7. **Candles are kept** (`index_candle`), because the free feed forgets 5 minute candles after 60 days. Every later search
   has more to test on.

## First result, 1 January 2027
5,616 strategies tried on real index prices, 30 kept, **none passed every check**. The best ones look as good by luck
98 to 100 times in 100. The page says so in its first line.

## Alternatives considered
- **Copy Delta's pages and search for Zerodha.** Quicker once, then every fix is made twice, and a third broker makes three.
- **Move Delta onto the workshop now.** Cleaner, but Delta has strategies in use and tests running, which must not change.
- **Let the league switch strategies by itself.** No switching rule helped in our tests, so a person decides.
- **Reset the league when rules change.** Forgetting losers would make the rest look better than they are.

## Consequences
- Option prices are estimated from the index and India VIX, for the search as well as the league. Real prices need Kite.
- Scalps are tested on about 60 days until the archive grows. That is little, and luck is hard to rule out.
- The replay closes at a stop the moment a candle touches it. The live paper trader looks at minute closes, so single
  trades can differ.
- The luck check in the league is looked at every day. Looking often makes a lucky pass more likely than the 5% says.
- Strategies in use and the league belong to the app, not to one signed-in person, like the paper trades.
- Nifty and Sensex move together, so a strategy that wins on both is one good sign, not two.
