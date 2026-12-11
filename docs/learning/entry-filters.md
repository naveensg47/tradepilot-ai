# Learning guide: entry filters (big picture, busy hours) and the live trade on the chart

Small candles are noisy. This change adds two cheap code rules that say "not now" before the AI
is even asked, and draws the open trade on the chart so you can watch the trade manager work.

Decisions and alternatives: [ADR-0033](../adr/0033-entry-filters-big-picture-busy-hours.md).

## 1. What got built, in the order to read it

| Step | Where (under `backend/modules/signal/src/main/java/ai/tradepilot/signal/`) | What to look at |
|---|---|---|
| 1 | `filter/Trend.java`, `FrameTrend.java`, `BigPicture.java` | Value objects: one reading per candle size, and how they combine (all must agree) |
| 2 | `filter/BigPictureReader.java` | `trendOf` is a pure function: EMA 20, EMA 50 and the close. `read` asks only for candles that have closed (`size.floor(at)`) |
| 3 | `filter/BusyHours.java`, `BusyHoursSettings.java` | Sessions in each city's own time zone; "opens in 5 h" from the next opening |
| 4 | `filter/EntryFilters.java` | The Facade both callers use, so they can never disagree |
| 5 | `pipeline/DecisionPipeline.java` | Busy hours right after the gold weekend pause; the big picture read after the regime; the check once code has a direction |
| 6 | `live/LiveAnalysisService.java` | The same rules for "Analyse now" |
| 7 | `backend/app/src/main/resources/db/migration/V20__analysis_run_big_picture.sql` | One nullable JSONB column: old rows stay valid |

Frontend (`frontend/src/`): `lib/bigPicture.ts` (badge words), `components/BigPictureBadge.tsx`,
`lib/liveTrade.ts` (lines and notes from a trade), `pages/InstrumentDetailPage.tsx`.

## 2. Concepts

**Multi-timeframe confirmation.** Traders call it "trade in the direction of the higher
timeframe". A 5 minute buy signal has better odds when the 1 hour and 4 hour charts are rising.
Here "rising" means the price is above the 50 EMA and the 20 EMA is above the 50 EMA: both are the
default lines on the chart, so you can check the badge yourself.

**Why "mixed" blocks both ways.** When 1h is up and 4h is down the market is turning or ranging.
That is where scalps get stopped out most, so the filter waits.

**Sessions and time zones.** London and New York change their clocks on different dates.
Storing "08:00 Europe/London" instead of "08:00 UTC" lets `java.time` handle daylight saving.
Compare `BusyHoursTest.daylightSavingMovesTheSession`.

**Facade pattern.** `EntryFilters` hides three classes behind three methods. The pipeline and
Analyse now call the same methods, so a change to a rule changes both.

**Telescoping constructors and Spring.** `DecisionPipeline` keeps its old constructor (filters
off) for existing tests and marks the new one `@Autowired`, so Spring knows which to use.

**Frontend: deriving chart lines from data you already have.** The trade manager writes each stop
move to the trade's audit log. The chart reads that log instead of a new API: fewer moving parts.

## 3. How to explore
1. Run the backend tests for the new parts:
   `./gradlew :modules:signal:test --tests '*BusyHours*' --tests '*BigPicture*' --tests '*Filters*'`.
2. Busy hours are off by default. Set `tradepilot.signal.busy-hours.enabled: true` and change
   `tradepilot.signal.busy-hours.sessions` in `application.yml` (for example add Tokyo,
   `Asia/Tokyo`, 09:00-15:00) and restart: Why no trades shows fewer "Market is quiet" rows.
3. On the Instrument page press **Analyse now** and compare the **Big picture** badge with the 1h
   and 4h charts and their EMA 20/50 lines.
4. With a testnet trade open, open its Instrument page: the green target, blue entry and red stop
   lines are drawn, and when target 1 is hit the red line jumps to the entry with a note.
5. In SQL: `SELECT skip_reason, count(*) FROM analysis_run WHERE decided_at > now() - interval
   '1 day' GROUP BY 1;` to see how often each filter holds a scalp back.
