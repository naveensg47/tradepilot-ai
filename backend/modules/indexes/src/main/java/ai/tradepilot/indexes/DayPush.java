package ai.tradepilot.indexes;

import java.util.List;
import java.util.Optional;

/**
 * The signal behind scalps and intraday trades, on closed 5 minute candles: the price pushes on in
 * the direction it has gone since yesterday's close. Same numbers as in the test on past prices.
 */
final class DayPush {

  private static final int BREAK_CANDLES = 6;
  private static final int FAST = 9;
  private static final int SLOW = 21;

  /** Candles over which the usual size is averaged. */
  static final int RANGE_CANDLES = 20;

  private DayPush() {}

  /**
   * A push in the day's direction.
   *
   * @param side the direction
   * @param reason what happened, in plain words
   * @param range usual size of a 5 minute candle in points
   */
  record Push(Side side, String reason, double range) {}

  /**
   * Judges the newest candle.
   *
   * @param candles closed 5 minute candles of the previous trading day and today
   * @param previousClose last price of the previous trading day
   * @return the push, or empty
   */
  static Optional<Push> judge(List<Candle> candles, double previousClose) {
    int n = candles.size();
    if (n <= RANGE_CANDLES) {
      return Optional.empty();
    }
    Candle now = candles.getLast();
    double day = now.close() - previousClose;
    if (day == 0) {
      return Optional.empty();
    }
    boolean up = day > 0;
    double range =
        candles.subList(n - RANGE_CANDLES, n).stream()
            .mapToDouble(c -> c.high() - c.low())
            .average()
            .orElse(0);
    String since = up ? "above" : "below";
    Side side = up ? Side.BUY : Side.SELL;
    List<Candle> before = candles.subList(n - 1 - BREAK_CANDLES, n - 1);
    boolean broke =
        up
            ? now.close() > before.stream().mapToDouble(Candle::high).max().orElseThrow()
            : now.close() < before.stream().mapToDouble(Candle::low).min().orElseThrow();
    if (broke) {
      return Optional.of(
          new Push(
              side,
              "The price closed %s everything of the last 30 minutes, and it is %s yesterday's close."
                  .formatted(since, since),
              range));
    }
    double fast = average(candles, FAST);
    double slow = average(candles, SLOW);
    boolean turned =
        up
            ? fast > slow && now.low() <= fast && now.close() > fast && now.close() > now.open()
            : fast < slow && now.high() >= fast && now.close() < fast && now.close() < now.open();
    if (turned) {
      return Optional.of(
          new Push(
              side,
              "The price %s and turned back %s, and it is %s yesterday's close."
                  .formatted(up ? "dipped" : "bounced", up ? "up" : "down", since),
              range));
    }
    return Optional.empty();
  }

  /** Average of the closes that gives newer ones more weight (exponential). */
  private static double average(List<Candle> candles, int length) {
    double weight = 2.0 / (length + 1);
    double average = candles.getFirst().close();
    for (Candle candle : candles.subList(1, candles.size())) {
      average += weight * (candle.close() - average);
    }
    return average;
  }
}
