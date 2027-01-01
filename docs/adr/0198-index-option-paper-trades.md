# ADR-0198: Scalp, intraday and swing paper trades in weekly options

**Status:** Accepted (2027-01-01; asked for by Naveen). Replaces decisions 2 and 3 of ADR-0197.

## Context
Naveen wants Nifty and Sensex to really trade, on paper: 10 to 20 scalps a day, about 10 intraday trades
and 2 to 5 swings. Empty tabs were not the answer. He asked for the best ideas, and for blunt results.
Real orders are not approved. Kite, which would give real option prices, is not bought.

### What past prices say
Scripts and results: project files, `reviews/index-study/` (`day.py`, `pace.py`, `union.py`, `swing2.py` on
real one-minute Nifty option prices of 2017 to 2020; `recentu.py`, `hour3.py`, `swingest.py` on estimated
prices since 2024). Results are a share of the most the trade can lose, after Zerodha's charges and 0.2% of
the price per side for the gap between prices. Ranges redraw whole days or expiries.

| Trade | Real prices 2017-2020 | Estimated prices, last 60 days (Nifty / Sensex) | Other check |
| --- | --- | --- | --- |
| **Scalp**: buy the option on a push with the day, up to 1 hour | 1,085 trades, 44% won, +0.9% (−1.0 to +2.7) | +0.5% / +1.4% | |
| The same, held 15 to 30 minutes | −0.4% and worse | −0.5% to −2.6% | |
| **Intraday**: sell a 1% wide spread on the same push, until 15:10 | 909 trades, 60% won, +2.5% (+0.2 to +4.7) | +4.6% / +2.8% | Hourly entries 2024-2026: −0.7% / −1.0% |
| **Swing**: buy a 2% wide spread on the 50-day trend's side at 15:00, until expiry or one usual day's move against it | 218 trades, 41% won, +24% (+1 to +47) | | One at a time 2024-2026: 0% / +12% (both ranges include zero) |
| Selling both sides at once (iron fly, condor) | −3% to −11% in the last 5 days before expiry | | Expiry day alone: mixed, only about 44 trades |

Hundreds of versions were tried, so the best ones look better than they are. **Nothing here is proven.** The
intraday spread is the most promising: it uses the loss of value over the day instead of paying for it. Its
worst day in the last 60 cost Rs 12,354 on Nifty and Rs 22,676 on Sensex at one lot per trade, because the trades
of one day all bet the same way. The last four trading days before this decision lost with all three types.

## Decision
1. **Run the best candidate of each type on paper** and let its record decide. Every type shows its past
   test in plain words.
2. **Signal for scalp and intraday** (`DayPush`): a closed 5 minute candle beyond the last 30 minutes, or a
   dip that turns back at the fast average, in the direction the price has gone since yesterday's close.
3. **At most** 12 scalps (one at a time), 5 intraday trades (45 minutes apart) and 1 swing at a time per
   index, as tested. That is about 10 scalps and 8 intraday trades a day, and 2 to 3 swings a week, over both.
   Forcing 20 scalps means shorter ones, and those lose.
4. **One lot**, and every trade has a fixed maximum loss.
5. **Free prices.** Index and India VIX candles of one minute from the feed of ADR-0195, behind the port
   `IndexCandles`. Option prices are worked out from them (`OptionPricer`) with 85% of India VIX, which is what
   real prices implied, and are always marked as estimates.
6. **Only trades that could have been taken.** A trade opens within 4 minutes of its signal and only on prices
   younger than 3 minutes. What ended while the app was off is ended from the minute candles of that time.
7. **Results after everything**: the gap between prices is in the fills; brokerage, taxes and exchange fees
   are listed as charges.
8. No AI calls, no order, no link to the trading modules (ADR-0195 decision 1 stands).

## Alternatives considered
- **Buy Kite now (Rs 500 a month).** It gives real option prices, but needs a sign-in every trading day, and
  has none of expired options, so it cannot test the past. The rules run without it; its prices would replace
  the estimates in `OptionDesk`.
- **Scalps of a few minutes.** Charges and the price gap are about 1% of the option each time and the
  moves before charges are near zero.
- **Selling options without a bought one.** Higher income, but no limit to the loss.
- **AI reads per trade.** About 20 reads a day would take $1 to $2 from the $10 limit, and the AI has not
  picked the side better than chance. Can be added as a comparison.
- **A day stop for the paper trades.** It was not in the test, so it would make the record a different rule.

## Consequences
- Estimated prices can be off by a tenth or more, most on expiry day. Before real money the record must be
  repeated with real prices.
- Both indexes move together and scalp and intraday share a signal: a bad day is bad everywhere.
- Lot sizes, holidays, expiry weekdays and charges are upkeep when the exchanges change them.
