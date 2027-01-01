# ADR-0195: Nifty 50 and Sensex suggestions, on paper

**Status:** Proposed (2027-01-01).

## Context
Naveen wants the app to cover Nifty 50 and Sensex, which trade on Zerodha Kite, as it covers Bitcoin
and gold on Delta. He has not asked for real orders there. Kite has no test account, so every order
would use real money. Live and past prices from Kite cost Rs 500 a month, and its access ends every
morning until someone signs in again. Bitcoin and gold, and the tests running on them, must not change.

### What past prices say
Rules were fixed before looking. Costs: 0.08% per trade in and out (Zerodha's futures charges for one
lot plus slippage) and 5% a year of futures premium, paid by buys and earned by sells. "R" is the amount
risked. Scripts and full results: project files, `reviews/index-study/`.

| Rule | Period | Trades (Nifty / Sensex) | Won | Average after costs |
| --- | --- | --- | --- | --- |
| Daily close beyond the 5-day high or low, with the 50-day trend | 19 years | 522 / 537 | 39% / 39% | +0.07 R / +0.08 R |
| The same, only since 2024 | 3 years | 81 / 75 | 32% / 40% | −0.18 R / +0.09 R |
| Random entries on the trend's side, daily | 19 years | | | +0.01 R / +0.02 R |
| The same rule on 1 hour candles (as on Bitcoin and gold) | 3 years | 101 / 94 | 38% / 38% | +0.03 R / +0.01 R |
| Break of the first hour, closed the same day | 3 years | 486 / 490 | 41% / 43% | −0.14 R / −0.14 R |
| The opposite of that break | 3 years | 486 / 490 | 37% / 35% | −0.18 R / −0.19 R |

No rule is proven: the 90% range of the daily rule still includes zero. Same-day trades clearly lose,
mostly to costs. The two indexes move together (correlation 0.99).

## Decision
1. **Suggest, follow on paper, never order.** A new module `indexes` stores each suggestion before the
   market opens and its result when it ends. It depends on no trading module, so it cannot place an
   order, take a trade slot or change a limit of the Bitcoin and gold autopilot.
2. **The daily rule**: entry at the next open, stop one usual day's move away, target twice that. Same
   numbers as in the test. When a day reaches both stop and target, the stop counts.
3. **Sized as one lot of the month's futures** (Nifty 65 units, Sensex 25 from the January 2027
   contracts), because an index cannot be bought. Levels are index prices; distances in points carry
   over to the future.
4. **Free daily prices** from the feed the app already uses for the dollar and crude, behind the port
   `IndexPrices`. A daily rule needs no live prices, so Kite is not needed yet.
5. **No AI calls.** The $10 daily limit stays for Bitcoin and gold.
6. **A suggestion seen too late is not made.** If the app was off until after the open, that price is
   gone, and the record must only hold trades that could have been taken.
7. Both indexes are suggested, and the page warns when they go the same way: that is one bet, not two.

## Alternatives considered
- **Options.** Buying them limits the loss to the price paid, but they lose value every day, and a right
  call on direction can still lose money. Their past prices are not in the free feed, so the rule could
  not be tested.
- **Only index levels, without a size.** It hides what a trade costs: one lot is worth about Rs 16
  lakh (Nifty) or Rs 21 lakh (Sensex), and one stop is about Rs 18,000 to 22,000.
- **AI reads like those on Bitcoin and gold.** They cost about $0.05 to $0.12 each, so an hourly read of
  both indexes adds about $0.60 to $1.40 a day, taken from the same $10, and so far the AI picks the side
  no better than chance. Can be added later as a comparison.
- **Same-day trades.** They lose in the test.
- **Adding the indexes to the existing symbol list.** That list drives Delta prices, orders, limits and
  the running tests.

## Consequences
- About two suggestions a month for each index. Thirty ended ones take about seven months.
- Holidays and lot sizes are configuration and need an update when the exchanges change them.
- Before any real order: a good paper record, Naveen's explicit yes, a Kite adapter for
  `ExchangeGateway`, a registered internet address and a check of futures prices against the index.
