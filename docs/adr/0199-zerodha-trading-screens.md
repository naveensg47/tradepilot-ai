# ADR-0199: Zerodha trading screens on free prices

**Status:** Accepted (2027-01-01; asked for by Naveen).

## Context
The Zerodha account (ADR-0196) had two daily suggestions, a results table and two tabs that said why they
were empty (ADR-0197). Naveen found nothing to work with there. He wants Nifty and Sensex to be as
complete as Delta, with scalps, intraday trades and swings every day. Kite is not connected, so there are
no broker prices. Yahoo's free feed has real index candles of one minute and longer, India VIX, sector
indexes and shares, but no volume for an index and no option prices.

## Decision
1. **Six menu entries:** Home, Charts, Options, Trades, Results, Settings. The first four are the phone's
   bottom bar. This replaces the tabs on Home from ADR-0197; the trade types are tabs of Trades.
2. **Use the free prices now** and show on every page how old they are. While the exchange trades, a
   price older than three minutes is called late.
3. **Say what is worked out.** Option prices come from the index and VIX (ADR-0198). The pages and every
   trade with such a price say so until Kite supplies real ones.
4. **Describe, don't predict.** Home says where the price is against the previous day's range and the first 15
   minutes, and how much of a usual day's move (from VIX) is used up. It does not say what comes next.
5. **Show the past test beside the live result.** Each type's page and the results table carry what its rule
   did on past prices, also when that was a loss. The number of trades a day Naveen aims for is shown as a
   target and never forces a trade.
6. **What moves the market:** `GET /api/v1/indexes/breadth` gives the day's move of sector indexes and of
   ten large shares. It is read at most once a minute, and only while somebody looks. No rule reads it.
7. **Up and Down, not Buy and Sell**, name a trade's direction, because a trade on a fall can be a bought put.

The chart, the result curve and the frame are the ones Delta uses, so both accounts improve together.

## Alternatives considered
- **Wait for Kite.** Real option prices, but an empty account until someone pays and signs in daily.
- **Show option prices without the warning.** It looks finished, and would mislead when money is at stake.
- **Volume on the charts.** The feed sends zero for an index; a row of zeros is worse than none.
- **Weight shares by their part of the index.** Better, but the weights change monthly and the app has no
  source for them.

## Consequences
- Yahoo promises nothing about its free feed. When it fails, the last prices stay with their time.
- The list of large shares in `application.yml` needs a check when the exchanges change the indexes.
- When Kite arrives, only the source of the prices changes; the screens stay.
