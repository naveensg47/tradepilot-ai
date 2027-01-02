package ai.tradepilot.backtest.pastday;

import ai.tradepilot.indexes.OptionLeg;
import ai.tradepilot.indexes.OptionPath;
import ai.tradepilot.indexes.PaperTrade;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.stream.IntStream;

/**
 * The options of one replayed trade and how their prices moved (ADR-0213). The path is stored as
 * columns, because a day holds thousands of its minutes.
 *
 * @param units units traded, one lot
 * @param legs the options
 * @param minutes minutes since the day's trading started, one per point of the path
 * @param money rupees won or lost after charges at each point
 */
public record DayOptions(int units, List<Leg> legs, List<Integer> minutes, List<BigDecimal> money) {

  /** Copies the lists. */
  public DayOptions {
    legs = List.copyOf(legs);
    minutes = List.copyOf(minutes);
    money = List.copyOf(money);
  }

  /**
   * One option.
   *
   * @param side {@code BUY} or {@code SELL}, what was done with it at the start
   * @param kind {@code CE} for a call, {@code PE} for a put
   * @param strike strike
   * @param expiry last trading day
   * @param entry price at the start
   * @param last price at the end, or the last known one
   * @param prices its price at each point of the path
   */
  public record Leg(
      String side,
      String kind,
      int strike,
      LocalDate expiry,
      BigDecimal entry,
      BigDecimal last,
      List<BigDecimal> prices) {

    /** Copies the list. */
    public Leg {
      prices = List.copyOf(prices);
    }
  }

  /**
   * The options of a paper trade for the screen.
   *
   * @param trade the trade
   * @param path how its options moved
   * @param opens when the day's trading started
   * @return its options
   */
  static DayOptions of(PaperTrade trade, OptionPath path, Instant opens) {
    List<OptionPath.Minute> points = path.minutes();
    List<Leg> legs =
        IntStream.range(0, trade.legs().size())
            .mapToObj(i -> leg(trade.legs().get(i), i, points))
            .toList();
    return new DayOptions(
        trade.units(),
        legs,
        points.stream().map(p -> (int) Duration.between(opens, p.at()).toMinutes()).toList(),
        points.stream().map(p -> p.net().setScale(0, RoundingMode.HALF_UP)).toList());
  }

  private static Leg leg(OptionLeg leg, int index, List<OptionPath.Minute> points) {
    return new Leg(
        leg.side().name(),
        leg.call() ? "CE" : "PE",
        leg.strike(),
        leg.expiry(),
        leg.entry(),
        leg.last(),
        points.stream().map(p -> p.prices().get(index)).toList());
  }
}
