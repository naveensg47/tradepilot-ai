# ADR-0164: One win rate, from placed trades after fees

**Status:** Accepted (2026-12-27; third of the five screen changes Naveen picked).

## Context
Four pages showed four win rates. They counted different things: Home the AI's ideas on paper before
fees, the others trades sent to Delta after fees, each over another period and rounded another way.
Even "7 days" meant whole days in India on Trades (ADR-0117) and a rolling 168 hours on Reports.

## Decision
1. **"Trades won" always means placed trades that made money after fees**, over all closed ones, with
   the count and the period next to it. Home, Trades, Reports and Strategies use the same two
   functions, `wonShare` and `wonCount`.
2. **Home** shows the last 7 days: the result and the trades won, from the same request as Trades
   with "7 days", and links there. Testnet and real money stay apart (ADR-0153).
3. **Report periods are whole days in India**, today included, like the date filters. This also
   moves the start of the funnel and order-quality reports. The go-live check is not affected.
4. **The AI's ideas get other words.** The card on the Autopilot page is "The AI's ideas on paper"
   and says how many were right. A backtest says "Won in this test".

The numbers can still differ between pages when the periods differ, and now each says which it is.

## Alternatives considered
- **The same period everywhere.** Seven days is right for a glance, 30 days or more for a judgement,
  and a strategy needs all its trades.
- **A new endpoint for Home.** The trade list already holds what is needed; one source is safer.
- **Removing the paper numbers.** They measure the AI's reading of the market, traded or not.

## Consequences
- With 200 or more trades in 7 days Home says "newest 200", because one answer holds no more.
- A new page that shows a win rate uses `wonShare` and `wonCount`, never its own division.
