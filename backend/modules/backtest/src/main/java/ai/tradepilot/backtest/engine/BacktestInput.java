package ai.tradepilot.backtest.engine;

import ai.tradepilot.backtest.BacktestSource;
import ai.tradepilot.backtest.strategy.StrategyConfig;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Instrument;
import ai.tradepilot.common.domain.Timeframe;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * Everything one replay needs; the engine reads nothing else.
 *
 * @param instrument the instrument (tick size, contract value)
 * @param timeframe signal candle size
 * @param signalCandles signal candles from the warm-up before {@code from} to {@code to}, oldest
 *     first
 * @param replayCandles the finest stored candles over {@code from} to {@code to}, oldest first;
 *     trades are managed on these
 * @param from first signal candle close considered
 * @param to end of the test
 * @param startingEquity opening balance
 * @param strategy the rules
 * @param source where trade ideas come from
 * @param recorded for {@link BacktestSource#RECORDED_AI}: the AI's direction by candle open time
 * @param highImpactEvents times of high-impact events, for the news blackout
 * @param fees fee model
 * @param resetZone time zone of the daily reset at 00:00
 * @param marketClosed tells whether the instrument's real market is closed at a moment (gold
 *     weekend pause, ADR-0029); {@code null} means always open
 */
public record BacktestInput(
    Instrument instrument,
    Timeframe timeframe,
    List<Candle> signalCandles,
    List<Candle> replayCandles,
    Instant from,
    Instant to,
    BigDecimal startingEquity,
    StrategyConfig strategy,
    BacktestSource source,
    Map<Instant, Direction> recorded,
    List<Instant> highImpactEvents,
    FeeModel fees,
    ZoneId resetZone,
    Predicate<Instant> marketClosed) {

  /** Copies the collections and rejects missing values. */
  public BacktestInput {
    Objects.requireNonNull(instrument, "instrument");
    Objects.requireNonNull(timeframe, "timeframe");
    Objects.requireNonNull(strategy, "strategy");
    Objects.requireNonNull(source, "source");
    Objects.requireNonNull(fees, "fees");
    Objects.requireNonNull(resetZone, "resetZone");
    if (startingEquity == null || startingEquity.signum() <= 0) {
      throw new IllegalArgumentException("startingEquity must be positive");
    }
    signalCandles = List.copyOf(signalCandles);
    replayCandles = List.copyOf(replayCandles);
    recorded = recorded == null ? Map.of() : Map.copyOf(recorded);
    highImpactEvents = highImpactEvents == null ? List.of() : List.copyOf(highImpactEvents);
    marketClosed = marketClosed == null ? at -> false : marketClosed;
  }
}
