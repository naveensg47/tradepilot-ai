package ai.tradepilot.tracker;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.signal.decision.SignalTracking;
import ai.tradepilot.signal.levels.TradeLevels;
import java.math.BigDecimal;
import java.time.Instant;

/** Shared test data: a 1h BTCUSD signal with entry 100, stop 90 and targets 110/120/130. */
final class TrackerFixtures {

  /** Open time of the signal's candle; the signal is valid from 10:00. */
  static final Instant CANDLE = Instant.parse("2026-12-07T09:00:00Z");

  /** When the signal's candle closed. */
  static final Instant CLOSE = CANDLE.plusSeconds(3600);

  /** Settings used by the tests: entry within one candle, time stop after 24. */
  static final TrackerSettings SETTINGS = TrackerSettings.defaults();

  /** Not instantiable. */
  private TrackerFixtures() {}

  /** A new long signal: entry 100, stop 90, targets 110, 120, 130. */
  static TrackedSignal longSignal() {
    return new TrackedSignal(
        41,
        "BTCUSD",
        Timeframe.H1,
        Timeframe.H1,
        CANDLE,
        Direction.LONG,
        new TradeLevels(
            bd("100"), bd("90"), bd("110"), bd("120"), bd("130"), bd("10"), bd("3"), null),
        SignalTracking.created(),
        CLOSE);
  }

  /** A new short signal: entry 100, stop 110, targets 90, 80, 70. */
  static TrackedSignal shortSignal() {
    return new TrackedSignal(
        42,
        "BTCUSD",
        Timeframe.H1,
        Timeframe.H1,
        CANDLE,
        Direction.SHORT,
        new TradeLevels(
            bd("100"), bd("110"), bd("90"), bd("80"), bd("70"), bd("10"), bd("3"), null),
        SignalTracking.created(),
        CLOSE);
  }

  /** A 1h candle opening the given number of minutes after the signal's close. */
  static Candle candle(int minutesAfterClose, String open, String high, String low, String close) {
    return new Candle(
        "BTCUSD",
        Timeframe.H1,
        CLOSE.plusSeconds(minutesAfterClose * 60L),
        bd(open),
        bd(high),
        bd(low),
        bd(close),
        bd("1"));
  }

  /** Time the given number of minutes after the signal's close. */
  static Instant at(int minutesAfterClose) {
    return CLOSE.plusSeconds(minutesAfterClose * 60L);
  }

  /** Short for {@code new BigDecimal(text)}. */
  static BigDecimal bd(String text) {
    return new BigDecimal(text);
  }
}
