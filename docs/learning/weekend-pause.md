# Weekend pause for every instrument (ADR-0048)

## What changed
From Friday 17:00 to Sunday 18:00 New York time, the autopilot takes no new trades on any
instrument. Open trades are still managed. The pause is on by default, and the switch is
`PUT /api/v1/autopilot/weekend-pause` with `{"enabled": false}`, shown on the Settings page.

## Flow
```
Candle close -> DecisionPipeline -> MarketHours.closedReason(symbol, closeTime)
   1. the instrument's own closure (gold, ADR-0029)
   2. WeekendPause window + switch (all instruments)       -> skip MARKET_CLOSED, no AI call
Ready trade tick -> ReadyTradeFirer -> MarketHours (same check)
WeekendPause.isOn(): memory cache -> weekend_pause row (V28) -> yml default
```

## Concepts
- **Minute of the week:** a weekly window is compared as minutes since Monday 00:00 in the
  market's own zone, so a window that wraps past Sunday and daylight saving both work.
- **Single-row table:** `id SMALLINT PRIMARY KEY DEFAULT 1` plus `CHECK (id = 1)` allows exactly
  one row, and `ON CONFLICT (id) DO UPDATE` turns a save into an upsert.
- **Constructor overloads for tests:** `MarketHours(settings)` keeps older tests working.
  Spring uses the `@Autowired` constructor, which takes the switch.

## How to explore
1. On a Saturday, watch the log or Why no trades: "Weekend pause: no new trades until SUNDAY
   18:00 (America/New_York)".
2. Switch it off with Postman (Autopilot > Weekend pause off). The next candle close reads the
   market again.
