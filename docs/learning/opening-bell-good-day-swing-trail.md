# Opening bell, protect a good day, swing trail (ADR-0068, 0069, 0070)

Three daily ideas from 2026-12-16, each in a different layer of the app. Reading them together
shows where each kind of rule belongs.

| Idea | Layer | Module / package | Changes |
| --- | --- | --- | --- |
| Protect a good day | Discipline (may we trade, how big) | `risk/discipline` | how much a trade risks |
| Swing trail | Trade management (running an open trade) | `execution/manager` | where the stop sits |
| Opening bell | Signal (when to look, what to tell the AI) | `signal/openingbell`, `signal/ailed` | when the AI reads |

## 1. Protect a good day
```
DisciplineEngine.compute
  pnlToday ≥ goodDayTarget (2% of balance at reset)?  or GOOD_DAY_PROTECTED logged today?
    goodDayStop = 1 → LOCKED_FOR_DAY "Good day protected: …"  (holds until midnight)
    goodDayStop = 0 → settings in force = DisciplineRules.halfSize(settings)
  → PreTradeGate reads status.settings().riskPct() → BracketOrderPlacer sizes from it
DisciplineEngine.evaluate → noteGoodDay: write GOOD_DAY_PROTECTED once a day
```
**Concepts.** *Overlay, not mutation*: like sleep mode, the half size is computed on top of the
stored settings and never saved, so midnight restores the trader's own value without any job.
*Sticky state from an event log*: "has it happened today?" is answered from `discipline_event`,
which survives restarts. *Ordering of strictness*: a setting where 0 means "off" breaks the simple
"lower is stricter" rule, so `DisciplineSetting.offAtZero` teaches `isTightening` that 0 is the
loosest value.

## 2. Swing trail
```
CandleClosedEvent (5m) → TradeManager.onCandleClosed → swingCandles[symbol] (last 30)
TradeManager.manage (every 2 s), stage after target 1:
  new 5m close? → StopRules.swingStop(direction, candles, strength 2, 0.1 ATR, tick)
     swing found  → stop = swing − buffer   (after TP2: tighter of swing and 1-ATR trail)
     none yet     → stop = best − 2 ATR     (old rule)
  tightens by ≥ 1 tick and ≥ 0.25 ATR from price? → editStopPrice on Delta, trade event
```
**Concepts.** A *swing low* (fractal) is a candle whose low is lower than the N candles on each
side; it is only *confirmed* N candles later, so the stop never reacts to the candle still
forming. *Pure functions for price maths* (`StopRules`) are unit-tested without the exchange.
*Fallback design*: a new rule that may have no answer (no swing yet) keeps the old rule underneath.

## 3. Opening bell
```
CandleClosedEvent (5m) → DecisionPipeline → ownReadOnly / ownReadOr
  AiLedRead.notNow → OpeningBell.at(symbol, close)
     CandleRepository.findLatest(5m) → range (first 15 min) + window (next 30 min)
     OpeningRangeReader.read → BREAKOUT / FAKEOUT for the newest candle, or empty
  setup? → read now (skip the pace)    AiLedRead.brief → "Opening bell (...)" block first
  Claude writes the plan (OPENING_BREAKOUT / OPENING_FAKEOUT) → same checks as every plan
GET /api/v1/autopilot/opening-bell → OpeningBell.today → Autopilot card
```
**Concepts.** *Opening range breakout (ORB)*: the first minutes set the day's early battle lines;
a strong close outside often runs one range height. *Fake-out*: when the breakout fails and price
closes back inside, the trapped breakout traders' stops fuel the move the other way. *Time zones*:
sessions are defined in each city's zone (`Europe/London`, `America/New_York`), so 08:00 London is
08:00 UTC in winter and 07:00 UTC in summer without code changes. *Stateless detection*: the
reader recomputes from stored candles, so a restart can neither repeat nor miss a setup.

## How to explore
- Settings › Discipline: change "Protect a good day once up" to 0.5 and watch the Autopilot page
  switch to half size after a small win (testnet).
- Log lines: `good day protected, half size until midnight`, `Stop moved under the last 5m swing
  low`, `London open: Breakout up (range …); the AI reads the market now`.
- Tests: `GoodDayTest`, `TradeManagerTest.afterTarget1TheStopFollowsEachNewFiveMinuteSwingLow`,
  `OpeningRangeReaderTest`, `OpeningBellTest`.
- SQL: `SELECT * FROM discipline_event WHERE event_type = 'GOOD_DAY_PROTECTED';`
  `SELECT setup_type, count(*) FROM signal WHERE setup_type LIKE 'OPENING_%' GROUP BY 1;`
