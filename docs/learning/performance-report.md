# Performance report and go-live check (ADR-0055, Phase 5)

## What changed
The Reports page shows how the autopilot's trades did (week, month, quarter or all time) and a
checklist of what must be true before real money: 4 weeks and 50 trades on the testnet, money
made after fees, losses kept small, no rule ever skipped, and the app and Delta agreeing.

## Flow
```
GET /api/v1/reports/performance?period=month
  PerformanceService.report
    JdbcPerformanceSource.closedTrades   trade WHERE status = CLOSED, oldest first
    JdbcPerformanceSource.discipline     pre_trade_check, discipline_event, trade_event counts
    PerformanceCalculator.compute        pure maths  → PerformanceReport

GET /api/v1/reports/go-live
  all-time report + last-14-days report + first trade time
    GoLiveGate.evaluate                  7 checks → GoLiveReadiness { ready, checks[] }
```

## Concepts
- **Expectancy beats win rate.** 70% wins of $1 and 30% losses of $3 is 0.7 − 0.9 = −$0.20 per
  trade: losing money with a high win rate. Expectancy = average result per trade.
- **R multiple** = result ÷ money risked. +2R means it made twice what it risked. It compares trades
  of different sizes fairly.
- **Profit factor** = money won ÷ money lost. 1.0 is break-even, 1.5+ is healthy.
- **Maximum drawdown** is measured from the highest point of the running result, because that is
  the fall the trader actually feels.
- **Pure function + thin adapter** (functional core, imperative shell): all the maths is in
  `PerformanceCalculator` and `GoLiveGate` with no database or clock, so tests are tiny and exact.

## Explore
- Read `PerformanceCalculatorTest.computesTheStandardNumbers`: five trades, every number worked
  out by hand in the comments.
- Change `tradepilot.go-live.min-trades` in `application.yml` and call `/api/v1/reports/go-live`.
