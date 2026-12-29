# ADR-0152: A phone heads-up near a waiting trade; four waiting trade ideas tested and left out

**Status:** Accepted (2026-12-27; ideas of 18 and 19 December, Naveen's go-ahead to build what is worth it)

## Context
Five ideas had waited since 18 and 19 December. One is a message: tell the trader when the price
comes near a waiting trade. Until now Telegram spoke when a trade was set (off by default, too
chatty) and when it started, so there was no time to open the chart and watch. The other four change
how trades are taken, so they had to prove themselves on past prices first.

## Decision
1. **Heads-up "Price near a waiting trade"** (`readyNear`, on by default, switch in Settings ›
   Alerts). `ReadyTradeNearWatcher` reads the in-memory book on every real-market price and
   publishes `ReadyTradeNearEvent`; `ReadyNearAlert` sends it. Trading code does not listen to it.
2. **Near** is at most one average candle range from the entry price, with at least half the way
   covered since the trade was set. A trade set close to the price does not ping at once.
3. **No floods**: per market at most one in 60 minutes and 6 in 24 hours. Nothing while the kill
   switch is on or the day is locked. In sleep mode it is only counted in the wake-up summary.
4. **The four trading ideas are not built** (next section).

Checked on the AI's 337 waiting trades of 11 to 24 December with 1-minute prices: 63 messages, 4 on
a middle day and 12 on the busiest, over both markets. The price went on to the entry after 56% of
them, half of those within 8.5 minutes. Without the limits it would have been 191 messages.

## The four ideas that were tested
Bitcoin 3 years and gold 8 months of 5-minute prices, after costs. "Newer months" played no part in
choosing: Bitcoin 2026, gold from 15 August 2026. R is the amount risked on one trade.

| Idea | Result |
|---|---|
| Enter in two halves, half on a pullback | No gain before costs (0 to -0.02R a trade): losers are always bought in full, some winners only by half. After costs the AI's own 133 started trades changed by -0.07 to +0.02R, and Bitcoin gained 0.04R only with the pullback a quarter of the way to the stop, because fewer contracts were bought in losing entries. |
| Close scalps when New York shuts | -0.01 to +0.02R on the trades still open then, within luck in both markets. Only 2 of the 64 real trades were open at that time, and the middle one lasted 15 minutes. |
| Squeeze, then burst | 5,760 versions. About 1 in 8 made money on older months; of those about 1 in 8 did on newer ones. The ten best of each market mostly lost afterwards. With two years of gold futures on 1-hour candles: still about zero. |
| Last trade of the day only for an A+ setup | Would hardly ever act: the limit was 20 trades a day from 15 December, the busiest day had 17, and only 3 of 57 graded trades were A+. Those 3 did no better than the rest, which proves nothing either way. |

The A+ grade needs the AI's own score, so past prices cannot judge the last idea fully. What they can
show, the 1-hour and 4-hour trends agreeing, lost a little less but still lost.

## Alternatives considered
- **Read `ready_trade` in the alert poller**, like the other trade alerts. Rejected: the table does
  not know the price, and "near" is over in minutes.
- **Remember sent heads-ups in the database.** Rejected: after a restart at worst one extra message.
- **Retry a failed message.** Rejected: a late heads-up is of no use.
- **Build two halves for Bitcoin only.** Rejected: the gain came from trading less in entries that lose.

## Consequences
- One more alert type, no migration (`alert_preference` holds any key).
- A second trade nearing its price within the hour stays silent; "Ready trade fired" still comes.
- Settings `tradepilot.signal.ready-near.*`. The scripts of the tests are in the project files,
  `reviews/waiting-ideas-study/`.
