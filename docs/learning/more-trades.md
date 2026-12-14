# More trades from the same reads (ADR-0053)

## What changed
The autopilot was losing trades the AI had already chosen. Seven small fixes, no rule loosened:

| Before | Now |
|---|---|
| A breakout ready trade died at once if the price was already past its stop | Waits for its trigger; the stop check runs only if the price started on the safe side |
| One failed balance read skipped the order | Three tries, then a balance read in the last 15 minutes |
| Orders used the whole balance x leverage, even with another trade open | Sized to 90% of the balance minus the margin open trades hold |
| Entries paused whenever prices were 1 s late (all day) | Paused at 2.5 s |
| An order that expired unfilled used up one of the day's trades | Only orders that can fill or did fill count |
| Only gold got the AI's own read | Bitcoin too, hourly |
| Quiet hours could spend the AI budget before New York opened | $1 kept back per market open still ahead today |

## Flow
```
AI read -> ReadyTradeBook.arm(price at arming)
tick -> ArmedTrade.stoppedBy  (only if armed on the safe side of the stop)
     -> ArmedTrade.triggeredBy -> ReadyTradeFirer -> SignalCreatedEvent
SignalCreatedEvent -> PreTradeGate (lag pause 2.5 s, trades/day = fillable entries only)
  -> BracketOrderPlacer.send
       WalletEquity.forSizing()      3 tries, then balance from <= 15 min ago
       freeMargin = 90% x balance - sum(open notional / leverage)
       PositionSizer.size(..., freeMargin)   risk on the whole balance, leverage on free margin
AiLedRead.notNow: own interval per symbol (BTC 1h), reserve $1 x opens still ahead today
```

## Concepts
- **Read the data before changing rules.** The visible limits (4 trades, score, cooldown) looked
  like the culprits; the database showed they never fired. The losses were in plumbing.
- **Retry, then degrade gracefully:** a transient network error should not cost a trade. Retry a
  few times with a growing pause, then fall back to a recent value with a clear log line, and only
  fail when there is nothing safe to use.
- **Margin vs risk:** risk (how much you lose at the stop) and margin (how much the exchange holds
  while the trade is open) are different limits. Tight stops make the margin cap bind first.
- **Budget pacing:** a daily budget spent first-come-first-served goes to the quiet hours. Keeping
  a reserve for the busy windows ahead spends it where the moves are.

## How to explore
1. `ReadyTradeBookTest.aBreakoutWithItsStopBetweenPriceAndTriggerWaitsForTheTrigger` replays the
   11 Dec gold breakout.
2. `BracketOrderPlacerTest` has the balance retry, the 15-minute fallback and the free-margin cases.
3. In psql, after a day:
   `SELECT status, count(*) FROM ready_trade WHERE created_at > now() - interval '1 day' GROUP BY 1;`
   FIRED should be well above STOPPED_OUT_FIRST now.
4. Log lines: "Wallet balance read 1 of 3 failed", "margin held by open trades",
   "kept for the 1 market open(s) still ahead".
