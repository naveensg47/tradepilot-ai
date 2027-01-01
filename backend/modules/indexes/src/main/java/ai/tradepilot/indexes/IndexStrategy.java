package ai.tradepilot.indexes;

import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.workshop.StrategyCard;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.Map;
import java.util.TreeMap;

/**
 * Every rule of one Nifty or Sensex strategy (ADR-0201). The search, the league and the live paper
 * trades all read it, so a strategy is the same everywhere.
 *
 * @param market key of the index
 * @param type how long its trades are held
 * @param candle length of the candles it looks at
 * @param setup when it enters
 * @param params values of that rule
 * @param play what it holds
 * @param stop distance of the stop from the entry, in usual candles for a scalp and in usual days
 *     otherwise; 0 for none
 * @param target distance of the target, in the same unit; 0 for none
 * @param holdMinutes longest life of a scalp; 0 for the others
 */
public record IndexStrategy(
    String market,
    PaperType type,
    CandleInterval candle,
    IndexSetup setup,
    Map<String, Integer> params,
    IndexPlay play,
    double stop,
    double target,
    int holdMinutes) {

  /** Day trades are closed now. */
  static final LocalTime DAY_TRADES_END = LocalTime.of(15, 10);

  private static final LocalTime SCALP_FROM = LocalTime.of(9, 35);
  private static final LocalTime SCALP_TO = LocalTime.of(15, 0);
  private static final LocalTime INTRADAY_FROM = LocalTime.of(9, 30);
  private static final LocalTime INTRADAY_TO = LocalTime.of(14, 30);

  /** Sorts the values of the rule. */
  public IndexStrategy {
    params = new TreeMap<>(params);
  }

  /** The built-in rule of a trade type (ADR-0198), one trade at a time. */
  static IndexStrategy builtIn(String market, PaperType type) {
    IndexPlay play = IndexPlay.of(type);
    return switch (type) {
      case SCALP ->
          new IndexStrategy(
              market, type, CandleInterval.M5, IndexSetup.DAY_PUSH, Map.of(), play, 2, 4, 60);
      case INTRADAY ->
          new IndexStrategy(
              market, type, CandleInterval.M5, IndexSetup.DAY_PUSH, Map.of(), play, 0, 0, 0);
      case SWING ->
          new IndexStrategy(
              market,
              type,
              CandleInterval.D1,
              IndexSetup.TREND_SIDE,
              Map.of("days", 50),
              play,
              1,
              0,
              0);
    };
  }

  /** Whether a candle that closes now may start a trade. */
  boolean mayStart(LocalTime candleEnd) {
    return switch (type) {
      case SCALP -> !candleEnd.isBefore(SCALP_FROM) && !candleEnd.isAfter(SCALP_TO);
      case INTRADAY -> !candleEnd.isBefore(INTRADAY_FROM) && !candleEnd.isAfter(INTRADAY_TO);
      case SWING -> true;
    };
  }

  /** The size that stop and target are measured in, in points; NaN while unknown. */
  double unit(IndexSeries series, int candleIndex) {
    return type == PaperType.SCALP ? series.usualCandle(candleIndex) : series.usualDay(candleIndex);
  }

  /**
   * When a trade ends at the latest.
   *
   * @param openedAt when it was opened
   * @param expiry last trading day of its options
   * @return the moment
   */
  Instant closeBy(Instant openedAt, LocalDate expiry) {
    if (type == PaperType.SWING) {
      return expiry.atTime(TradingDays.CLOSE).atZone(TradingDays.INDIA).toInstant();
    }
    Instant end =
        openedAt
            .atZone(TradingDays.INDIA)
            .toLocalDate()
            .atTime(DAY_TRADES_END)
            .atZone(TradingDays.INDIA)
            .toInstant();
    Instant held = openedAt.plusSeconds(holdMinutes * 60L);
    return holdMinutes > 0 && held.isBefore(end) ? held : end;
  }

  /** The strategy as a card for the workshop. */
  StrategyCard card() {
    Map<String, String> spec = new TreeMap<>();
    spec.put("setup", setup.name());
    spec.put("params", IndexSetup.write(params));
    spec.put("play", play.name());
    spec.put("stop", String.valueOf(stop));
    spec.put("target", String.valueOf(target));
    spec.put("hold", String.valueOf(holdMinutes));
    StrategyCard card =
        StrategyCard.of(
            market,
            TradingStyle.valueOf(type.name()),
            setup.label(),
            candle.code(),
            setup.words(params, candle),
            exitWords(),
            spec);
    return equals(builtIn(market, type)) ? card.named(type.strategy()) : card;
  }

  /** Reads a card back. */
  static IndexStrategy of(StrategyCard card) {
    Map<String, String> spec = card.spec();
    return new IndexStrategy(
        card.market(),
        PaperType.valueOf(card.type().name()),
        Arrays.stream(CandleInterval.values())
            .filter(i -> i.code().equals(card.candle()))
            .findFirst()
            .orElseThrow(),
        IndexSetup.valueOf(spec.get("setup")),
        IndexSetup.read(spec.get("params")),
        IndexPlay.valueOf(spec.get("play")),
        Double.parseDouble(spec.get("stop")),
        Double.parseDouble(spec.get("target")),
        Integer.parseInt(spec.get("hold")));
  }

  /** What it holds and when it closes, in plain words. */
  private String exitWords() {
    String unit =
        type == PaperType.SCALP ? "usual %s candles".formatted(candle.code()) : "usual days";
    String latest =
        switch (type) {
          case SCALP -> "after %d minutes".formatted(holdMinutes);
          case INTRADAY -> "at 15:10";
          case SWING -> "when the options run out";
        };
    StringBuilder out = new StringBuilder(play.words()).append(". Closes ");
    if (stop > 0) {
      out.append("after a move of ").append(plain(stop)).append(" ").append(unit);
      out.append(" against it, ");
    }
    if (target > 0) {
      out.append("after ")
          .append(plain(target))
          .append(" ")
          .append(unit)
          .append(" in its favour, ");
    }
    return out.append(stop > 0 || target > 0 ? "or " : "").append(latest).append(".").toString();
  }

  /** A number without needless decimals. */
  private static String plain(double value) {
    return value == Math.rint(value) ? String.valueOf((long) value) : String.valueOf(value);
  }
}
