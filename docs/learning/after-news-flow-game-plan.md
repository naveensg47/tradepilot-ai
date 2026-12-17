# After the news, buyers vs sellers, morning game plan (ADR-0078, 0079, 0080)

Three daily ideas from 2026-12-17. Like the 16 December set, each sits in a different layer, and
none of them gives code the power to place a trade on its own.

| Idea | Layer | Module / package | Changes |
| --- | --- | --- | --- |
| After the news | Signal (when to look, what to tell the AI) | `signal/afternews`, `signal/ailed` | when the AI reads |
| Buyers vs sellers | Market data + signal check | `marketdata/orderflow`, `exchange-delta`, `signal/flow` | which plans go through |
| Morning game plan | Insight (information only) | `analysis/gameplan`, `signal/gameplan`, `notification` | what the trader sees |

## 1. After the news
```
5m CandleClosedEvent → DecisionPipeline → AiLedRead.notNow
  AfterNews.at(symbol, close)
    EventCalendar.highImpactBetween(close − 60 min, close − 5 min)   (releases still in window)
    CandleRepository.findLatest(5m)  → spike (the candle the release is in), before, after
    NewsSpikeReader.isSpike(spike, before)      range ≥ 1.5 × usual candle?
    NewsSpikeReader.read(spike, after)          follow-through or reversal on the newest candle?
  setup → read now (past the pace), brief starts with "After the news (US CPI, …)"
AI answers NEWS_FOLLOW_THROUGH / NEWS_REVERSAL → same checks → PreTradeGate
  (the trader's "Pause after big news" still vetoes until it ends)
```
**Concepts.** *Pure core, thin shell*: `NewsSpikeReader` only sees candles, so it is trivially
testable and would work unchanged in a replay; `AfterNews` does the I/O (calendar, candles).
*Stateless detection*: "fires once per release" is not a flag in memory but a rule over the
candles ("no earlier candle qualified"), so a restart can never fire twice or forget.
*Respect the safety layer*: the setup makes the AI look; it never lifts the pause. That is why
the card shows `tradesFrom`, the later of the spike's close and the end of the trader's pause.

## 2. Buyers vs sellers
```
@Scheduled every 3 s → OrderFlowMeter.poll
  RecentTradesSource.recent(symbol)              port in common/exchange
    DeltaRecentTrades → GET /v2/trades/{symbol}   adapter in exchange-delta (real market, no key)
  Tape.addAll(poll) / trim(now − 3 min)           counts per (second, price, size, side)
OrderFlowMeter.reading(symbol) → buy % / sell % / control
DecisionPipeline.evaluate: flow.apply(symbol, rules.apply(judgement))
ReadyTradeFirer.check:     flow.apply(symbol, evaluator.evaluateAiPlan(…))
  other side in control → Rejected(ORDER_FLOW_AGAINST, "Sellers are in control (66% …)")
```
**Concepts.** *Ports and adapters*: the meter depends on `RecentTradesSource`, not on Delta, so a
Zerodha tape could plug in later and tests pass a lambda. *Decorator*: `OrderFlowCheck.apply`
wraps an `Evaluation` and returns it unchanged or as a rejection, so both trade paths get the
same rule with one line each. *De-duplication without ids*: Delta stamps trades to the second
and gives no trade id, so the tape compares each poll with the last by count per key. *Fail
open*: no reading, a quiet tape or balanced flow lets trades through; only a clear push the
other way stops one.

## 3. Morning game plan
```
GamePlanJob (every 5 min + start-up) → GamePlanService.makeIfMissing  (after 07:00 London)
  facts: news times (EventCalendar), opens (OpeningBellSettings), per open market:
         price, MultiFrameView 4h/1h/15m reads, market inputs, buyers vs sellers, headlines
  GamePlanWriter.write(facts) → ClaudeGamePlanWriter (structured output ClaudeGamePlan)
  GamePlan kept in an AtomicReference; GamePlanMadeEvent published
GamePlanAlert (@EventListener, @Async) → AlertService.deliver(GAME_PLAN)  → Telegram
GET /api/v1/game-plan, POST /api/v1/game-plan/refresh (at most every 30 min) → Home card
```
**Concepts.** *Events between modules*: the signal module publishes `GamePlanMadeEvent`; the
notification module listens. Signal never knows Telegram exists. *Structured output*: the answer
must match the JSON schema derived from `ClaudeGamePlan`, so parsing never fails on free text.
*Facts vs opinions*: news times and opens come from code and are always right; the lean and
scenarios come from the AI and are labelled "a plan, not a promise". *Idempotent schedule*: the
job runs every 5 minutes and asks "is today's plan missing and its time passed?", which also
covers a restart and keeps the plan time in one setting.

## How to explore
- Tests: `NewsSpikeReaderTest`, `AfterNewsTest`, `OrderFlowMeterTest`, `OrderFlowCheckTest`,
  `DeltaRecentTradesTest`, `GamePlanServiceTest`, `ClaudeGamePlanWriterTest`, `GamePlanAlertTest`.
- Logs: `after US CPI: Move carried on up … the AI reads the market now`, `Order flow BTCUSD:
  Buyers 64%, …` (only when control changes), `skipped: Sellers are in control`, `Game plan for
  … made (morning)`.
- Try the tape yourself: `curl https://api.india.delta.exchange/v2/trades/BTCUSD` and look at
  `buyer_role` / `seller_role`.
- Endpoints: `/api/v1/autopilot/after-news`, `/api/v1/market/order-flow`, `/api/v1/game-plan`.
