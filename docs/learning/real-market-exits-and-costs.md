# Testnet trades judged on the real market, and costs in the size (ADR-0113)

Built from a real post-mortem: the 9 autopilot trades of 2026-12-21. Two of the six losses were
stops that only the testnet's price reached, and every loss was bigger than planned because fees
came on top. This note shows how the fix is wired and the ideas behind it.

| Change | Layer | Module / package |
| --- | --- | --- |
| Second price socket to the real market | Market data | `common.exchange.RealMarketPriceStream`, `exchange.delta.DeltaRealMarketStream`, `marketdata.live.RealMarketPrices` |
| Triggers on real prices | Signals | `signal.ailed.ReadyTradeWatcher` |
| Shift stored per trade, backstop orders | Execution | `execution.autopilot.RealMarketFrame`, `BracketOrderPlacer`, Flyway V65 |
| Exits on real prices | Execution | `execution.manager.TradeManager` |
| Costs in the size and break-even | Risk + execution | `risk.sizing.PositionSizer`, `execution.autopilot.TradingCosts`, `StopRules.breakEven` |

## 1. Two markets, one plan
```
Delta India real market ──socket──▶ DeltaRealMarketStream ──▶ RealMarketPrices ──RealMarketPriceEvent──┐
Delta testnet           ──socket──▶ DeltaWebSocketStream  ──▶ LivePriceService ──TickerUpdatedEvent──┐ │
                                                                  (stand-in when the real one is silent)│ │
                                                                                                         ▼ ▼
ReadyTradeWatcher ◀── RealMarketPriceEvent        TradeManager.manage ── RealMarketFrame.priceFor(trade)
   fires entries on the real price                    = real price + trade.price_shift
BracketOrderPlacer.align: shift = testnet now − real now   → stored in trade.price_shift
   order to Delta: entry + shift, stop/target + shift, Delta's stop/TP 0.15 % further out (backstop)
```
**Concepts.**
*Frame of reference.* The AI's levels live in "real market" coordinates; orders live in "testnet"
coordinates. Instead of converting once and forgetting (the old way), the trade keeps the
conversion (`price_shift`) and every later comparison converts the live real price into the trade's
coordinates. This is the same idea as storing a timestamp in UTC and converting at display time.
*Ports and adapters.* `RealMarketPriceStream` is a separate port, not a second `MarketDataStream`
bean, so the main price feed's wiring does not change and Spring never has two candidates for it.
The Delta adapter reuses the existing socket class (composition), pinned to the real host.
*Graceful degradation.* When the real socket is quiet for 5 s, the testnet price stands in, flagged
`realMarket=false` and logged once. Trading never stops because a helper feed failed.
*Defence in depth.* The app closes at the real stop; Delta's own stop sits a little further out and
only fires if the app is down. Two independent layers, each enough on its own to cap the loss.

## 2. Costs are part of the risk
```
risk per contract = (|entry − stop| + round-trip fees with tax + usual stop slippage) × contract value
contracts         = floor(equity × risk% ÷ risk per contract)

fees (points) = entry × taker% × 2 × (1 + GST 18%)     BTC at 45,600 ≈ 54   gold at 3,640 ≈ 0.86
```
*Why it matters.* A 100-point Bitcoin stop with 64 points of costs risks 1.64x what the old formula
assumed. Counting them makes the planned 1.5% the real 1.5%.
*Break-even that really is break-even.* The stop after target 1 now sits at least the round-trip
fees past the entry.

## 3. A tiny race, fixed by not starting it
Trade 49's target 1 was also its final target. The take-profit on Delta and the manager's partial
exit fired together; Delta refused the second one. The manager now checks for that case and lets the
take-profit do the whole close. Lesson: when two actors can act on the same event, give it to one.

## How to explore
- `TradeManagerRealMarketTest`: a testnet dip through the stop that does nothing, a real-market touch
  that closes, the fallback, the backstop stop on Delta, and target 1 = final target.
- `BracketOrderPlacerTest.judgesATestnetTradeOnTheRealMarketWithABackstopOnDelta` and
  `feesAndSlippageAreCountedInTheSize`: work the numbers by hand.
- `RealMarketPricesTest`: which price triggers see on the testnet, during an outage and on the real
  account.
- In the logs: "Starting Delta real-market prices", "Real-market price socket CONNECTED", "plan moved
  by … (real market …)", "The real market reached the stop …".
- In the database: `SELECT id, symbol, price_shift FROM trade ORDER BY id DESC LIMIT 10;`
