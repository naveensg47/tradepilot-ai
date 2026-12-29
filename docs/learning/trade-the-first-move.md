# Trading the first move after news (ADR-0168)

## How it works
```
calendar (Forex Factory) -> NewsMoveTrader.prepare() every 20 s: a tested release in the next 90 s?
  -> timer: 2 s before   remember the last trades
  -> timer: 5 s after    read the newest trade, compare
     -> NewsMoveRule: 0.1% or more? which way? entry, stop, target
     -> store the reading, publish SignalCreatedEvent
        -> PreTradeCheckRunner (at most 1% risk) -> PreTradeGate (only the news pause is lifted)
           -> BracketOrderPlacer -> TradeManager: stop, target or 2 hours
```

## Concepts
- **Minute candles hide the fight.** A candle shows high and low, not which came first. Whether a stop survives
  the first 20 seconds can only be seen second by second.
- **The worst price in the second.** A stop during a jump does not fill at its price. A test that assumes it
  does makes every news strategy look good.
- **A pattern can be true and still not pay.** The fake move happens, but trading its return needs it to be
  recognised in time and to pay for the fees.
- **Keep some data unseen.** The rule was found on 2024 to 2026 and then run once on 2022 and 2023.
- **How lucky is lucky?** Give each release a random direction, find the best version again, and repeat. If
  chance often does as well, the result means nothing.
- **Mark price and last trade.** The mark price is smoothed so that one odd trade cannot trigger stops. That
  makes it the wrong thing to read when seconds matter.
- **A thread of its own.** Shared scheduler threads can be busy with something else at the one second that counts.

## How to explore
- `NewsMoveRuleTest` shows the rule, `NewsMoveTraderTest` every reason nothing is traded.
- `PreTradeGateTest.aNewsTradePassesTheNewsPauseAndNothingElse` shows what the exception does not lift.
- `GET /api/v1/autopilot/news-move` shows the switch, the results and the newest releases.
- In the log look for `News trade ready` and `NEWS TRADE`.
