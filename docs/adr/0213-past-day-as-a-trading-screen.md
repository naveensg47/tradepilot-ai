# ADR-0213: A past day looks like a live trading screen, with its option chain

**Status:** Accepted (2027-01-02; asked for by Naveen).

## Context
"Trade a past day" (ADR-0200) listed trades in one line each and counted a result only when a trade had ended. For Nifty and
Sensex it did not even say which option was traded. Naveen asked for the page to work like live trading: open trades, closed
trades and profit side by side, options by strike with how far each moved, and the option chain of that day.

**Can real past option prices be had?** Checked on 2027-01-02:

| Source | What it has | Why not now |
| --- | --- | --- |
| Zerodha Kite Connect | Live options | Nothing for options that have expired |
| Upstox, Dhan, Fyers | Minute prices of expired options | An account there, and for some a paid plan |
| NSE daily files | Open, high, low, close of every option | One price a day, no minutes; not reachable from the build machine |
| Zenodo 10899828 | Real minutes, Nifty | 2017 to 2020 only |

## Decision
1. **Prices stay estimated, from the index and India VIX minute by minute, and say so** in the chain, above the open trades
   and in the notes. The estimate is the one the trades were opened and closed at (`OptionDesk`), so the last price of an
   option always agrees with the booked result.
2. **Each trade carries its options and their path:** strike, expiry, paid price, a price per minute and the result after
   charges per minute, until the trade or the day ends. Bitcoin and gold have no options; the page works out their running
   result from the candles, before charges.
3. **The chain is one answer for the whole day**, every five minutes, about 65 KB. Asking per moment would mean a request every
   second at full speed. On an expiry day there are two chains, because swings use the next expiry.
4. **The clock decides what is shown**, in `lib/dayDesk.ts` only, as in `lib/pastDay.ts`: no later price, no later high or low.
5. **Booked and running money are shown apart.** A trade that is ahead is not yet a win.
6. **The hidden-day game uses the same lists**, without expiry dates and without the chain: both would give the day away.

## Alternatives considered
- **Pricing in the browser.** It would need a second copy of the formula, and two copies drift apart.
- **Showing the chain without the word "Estimated".** It would look exactly like real quotes, and they can differ by a tenth.

## Consequences
- A single estimated price can be off by a tenth or more; on fast days options cost more than shown.
- Nothing is stored and no migration is needed. When real prices come, only the source behind `PastOptions` changes.
