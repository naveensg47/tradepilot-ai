# Live market inputs (ADR-0047)

## What changed
Every AI read now has a "Live market inputs" block. For example:
```
- order book (real market, within 1% of 3704.45): bids 8.3M vs asks 28.9M contracts (asks 3.5x heavier); within 0.25%: ...
- biggest resting bids (possible support): 3692.65 (11.8 points away, 4.1x a normal level)
- biggest resting asks (possible resistance): 3716.57 (12.1 points away, 5.0x a normal level)
- US dollar index 99.12: -0.28% today, -0.05% in the last hour (a falling dollar usually lifts gold...)
- Euro in US dollars 1.0677: -0.21% today, +0.12% in the last hour (a rising euro means a falling dollar...)
- US 10-year yield 4.152%: -3 bp today, -0.8 bp in the last hour (...)
- WTI crude oil 71.3: +1.2% today (...)
- HIGH-IMPACT NEWS ALERT: USD CPI m/m (forecast 0.3%, previous 0.2%) in 10 min: ...
- high-impact releases later (UTC): Fri 15:00 USD Retail Sales m/m (previous 0.4%)
```

## Design
```
MarketContextService.marketInputs(symbol)
  -> MarketInputs (facade, fail soft per input)
       -> OrderBookService   @Order(10)  on demand, 20 s cache   (Delta public REST)
       -> MacroService       @Order(20)  every 5 min, in memory  (Yahoo chart JSON)
       -> NewsAlertService   @Order(30)  every 30 min + 1 min alert check (ForexFactory JSON)
DecisionPipeline / LiveAnalysisService: request.withMarketInputs(...)
SetupPromptBuilder: "Live market inputs" block, prompt setup-judge-v8
```

## Concepts
- **Strategy + facade:** each input is a small bean behind one interface, and Spring injects
  `List<MarketInput>` in `@Order` order. A new input is one class.
- **Pure core, thin I/O:** `Liquidity.of`, `MacroQuote.line` and `NewsAlert.of` are pure, so the
  tests feed them fixed JSON with no network.
- **Liquidity walls:** a resting order many times bigger than a normal level often slows or turns
  price. Stops just in front of a wall get run, so stops go beyond it.
- **Basis points:** 1 bp = 0.01 percentage point. A move from 4.182% to 4.152% is -3 bp.
- **Release spikes:** the first move after a release often reverses. Pros trade the level that
  holds once things settle.

## How to explore
1. Start the app and call `GET /api/v1/insights/market-inputs?symbol=XAUTUSD` (in Postman, under
   AI Insights).
2. Watch the log for "Economic calendar this week: N high-impact release(s) kept" and, near a
   release, "News alert ...".
3. Turn any input off under `tradepilot.context.order-book|macro|news-alerts.enabled`.

## Late prices, and testing an idea before building it (ADR-0131)

Free feeds are often late. Yahoo lists the dollar index as 30 minutes behind but currencies as live,
so the AI now also gets euro/dollar, and a price 10 or more minutes old says so.

The same work tested an idea: "gold follows the dollar a minute later". To test such a claim, compare
gold's move with the dollar's move in the same minute, then shift gold by one minute, two minutes and
so on. If gold followed, the shifted numbers would be high. They were near zero: both moved in the
same minute, so there was nothing left to catch.
