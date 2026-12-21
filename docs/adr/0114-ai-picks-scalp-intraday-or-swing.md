# ADR-0114: The AI picks scalp, intraday or swing for every trade

**Status:** Accepted (2026-12-21; Naveen: "It should also take swings, intraday trades if there are
any opportunities, not just scalps. Scalps are very risky as the SL will be close.")

## Context
Each instrument has one trading style (ADR-0029), Scalp by default. The AI's own read (ADR-0037,
ADR-0039) runs on 5 minute closes and is shown the 4h, 1h and 15m charts, but its plan was then
checked against the instrument's style only:

- the stop had to be 0.75 to 2.5 times the **5 minute** ATR (gold: roughly 2 to 8 points), so a stop
  beyond a 15 minute or hourly level was rejected as "more than this style allows";
- the prompt said "the trader's targets are small for Scalp, judge the next few candles";
- the trade manager trailed and timed out the trade on the signal's candles: 24 five-minute candles
  is a 2 hour time stop, and after TP1 the stop hung under 5 minute swings.

So every trade was a scalp with a tight stop that ordinary noise or a retest takes out.

## Decision
1. **The AI picks a trade type per trade** (prompt `setup-judge-v13`): `tradeType` SCALP, INTRADAY or
   SWING on its own plan and on every trade-map trade. The system prompt explains each type and
   tells it to prefer intraday or swing when the 15m or 1h chart offers a clean setup with room.
2. **Each type is checked on its own chart.** `TradeTypes` (signal.style) offers every allowed type
   with its limits now: the type's `StyleProfile` (already configured under
   `tradepilot.signal.styles.profiles`) times the ATR 14 of the type's candle size (5m, 15m, 1h).
   The brief lists one stop range per type. `TypedPlanCheck` (signal.ailed) checks the plan with the
   chosen type's limits, both at the close and when a trade-map trigger fires.
3. **The type is stored** (Flyway V66): `signal.trading_style`, `signal.style_timeframe`,
   `signal.style_atr`, `ready_trade.trading_style`.
4. **Trades are managed on their own chart.** The trade manager's seed uses `style_timeframe` and
   `style_atr` when set, so a swing trails on hourly ATR and has a 24 hour time stop (24 candles of
   1h), an intraday trade 6 hours. After TP1 the swing trail follows the swings of the trade's own
   chart when that is bigger than the 5 minute swing trail (ADR-0073 amendment).
5. **Ready trades may wait longer**: up to 2 h for a scalp, 4 h intraday, 8 h swing.
6. **UI**: `GET /autopilot/trades` gives `tradeType`, `tradeTypeChart`, `tradeTypeInferred` and
   the planned `target1..3`. The Trades page has All / Scalp / Intraday / Swing tabs and a results
   card per type. The Instrument chart draws every waiting and open trade (not just the newest) with
   Entry, SL, TP1, TP2, TP3 labelled by type ("Swing #61 TP1"). Waiting trades show their type.
7. **Switches**: `tradepilot.signal.trade-types.enabled` (default true) and `allowed` (default all
   three). Off means every plan follows the instrument's style, as before.

Code setups and adopted strategies still follow the instrument's style; this ADR is about the AI's
own reads, which make almost every trade now.

## Alternatives considered
- **Switch the instrument's style to Swing.** One style for all trades would lose the scalps the AI
  does well at the London and New York opens, and the AI would still not choose.
- **Simply widen the scalp stop range.** A wide stop on 5 minute sizing either makes the size tiny or
  takes a swing's risk with a scalp's targets, time stop and trail. The trade's whole life has to
  follow its chart, not only the stop check.
- **Read every 15m and 1h close separately.** More AI calls against the $5 a day cap; the 5 minute
  read already sees all charts, so one read can plan any type.

## Consequences
- Wider stops on intraday and swing trades mean smaller sizes for the same 3% risk, and fewer,
  longer trades. Fees are a smaller share of a bigger move.
- Signals made before V66 have no stored type; the Trades page shows the type of their candle size
  (5m scalp, 15m intraday, 1h swing) and marks it as worked out.
- Not in the backtest or strategy search yet; the nightly review scores types once there is data.
