# ADR-0079: Buyers vs sellers meter (who is pushing, from the real market's tape)

**Status:** Accepted (2026-12-17; daily idea approved by Naveen)

## Context
Breakouts nobody is buying fail. Each trade on Delta's public tape says whether the buyer or the
seller was the taker (crossed the spread because they wanted in now). The share of taker volume
over a few minutes is the simplest honest measure of who is pushing. The live WebSocket feed is on
the testnet (ADR-0021), where few people trade, so its tape says nothing about the real market.
Analysis already reads real-market candles (ADR-0034).

## Decision
1. **Source.** `DeltaRecentTrades` polls Delta India's public `GET /v2/trades/{symbol}` on the
   history host (real market, no key) every **3 seconds** per instrument. It returns the newest
   ~50 trades (7-15 seconds of trading), so nothing that matters is missed. `buyer_role = taker`
   is a buy push, `seller_role = taker` a sell push.
2. **Meter.** `OrderFlowMeter` (marketdata module, in memory) keeps the last **3 minutes**.
   Delta stamps trades to the second, so a poll is compared to the last by count per (second,
   price, size, side): twin trades still count twice, a trade seen in two polls once.
   Buyers' and sellers' share of the volume; **60%** or more puts a side in control; fewer than
   **20 trades** is too quiet to call. Settings `tradepilot.marketdata.order-flow.*`.
3. **Entry check.** `OrderFlowCheck` wraps every judged plan in `DecisionPipeline` (code
   candidates and the AI's own read) and every fired ready trade: a buy is skipped with
   `ORDER_FLOW_AGAINST` while **sellers** are in control, a sell while **buyers** are. Balanced,
   quiet or unknown flow lets the trade through. Switch: `tradepilot.signal.order-flow-check.enabled`.
4. **The AI sees it.** One line ("Buyers 64%, sellers 36% of the last 3 minutes' trading (412
   trades): buyers in control") is added to the live market inputs, with a prompt rule.
5. **Page.** `GET /api/v1/market/order-flow` returns each instrument's reading for the meter.

## Alternatives considered
- **"Only enter when my side is in control"** (the idea's first wording). Stricter: balanced flow
  would block most entries, against Naveen's rule that filters must not choke trading (65-70% win
  rate is fine). Chosen instead: block only when the other side clearly controls the flow.
- **The testnet WebSocket tape.** Real-time, but measures the wrong market.
- **Real-market WebSocket.** Faster, but a second socket and connection management for a
  3-minute statistic; polling is enough and failure-isolated.
- **Order book imbalance.** Already in the AI's inputs (ADR-0047); resting orders can be pulled,
  executed trades cannot.

## Consequences
- About 0.7 requests per second to Delta's public API; failures only mean no reading (trades go
  through).
- Adopted-strategy trades that skip the AI are not checked yet.
- After a restart the meter needs up to 3 minutes to fill; until 20 trades it reads "too quiet".
