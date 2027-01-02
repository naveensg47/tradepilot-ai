# Trades at fixed hours (ADR-0209)

## What changed
Three rules act at a fixed New York time. One trades gold on the Delta testnet at the end of the nightly pause;
two practise on Bitcoin around the US open. The Trades page shows them in one card.

## How it works
```
5 minute candle closes (CandleClosedEvent)
  -> HourTrader: is it 17:55 in New York, Monday to Thursday, and is the switch on?
     -> HourPlan: did gold move enough since 17:00? which side, stop, target
        -> publish SignalCreatedEvent -> the same safety checks and orders as every trade
           -> TradeManager with exit plan GOLD_NIGHT_RETURN: stop, target or 35 minutes

The card asks HourTradeController
  -> HourPractice replays the finished days from stored candles with the same HourPlan
```

## Concepts
- **Busy is not the same as predictable.** The busiest hours move the most, but up and down are equally likely.
  A rule needs a reason why one side is more likely.
- **Look for a reason, then test it.** The gold rule trades a moment when one market is closed and another is not.
- **Use the market's own clock.** India has no summer time, New York does. A rule in Indian time would be an hour
  wrong for half the year, so the rule uses the New York zone.
- **Count every try.** Among 26,000 rules, hundreds look good by luck. Choose on old years, judge once on new ones.
- **One rule, two uses.** Practice and orders call the same `HourPlan`, so they cannot drift apart.

## How to explore
- `HourPlanTest` shows each rule with a handful of candles.
- `HourTradeIT` runs the whole path against a real database.
