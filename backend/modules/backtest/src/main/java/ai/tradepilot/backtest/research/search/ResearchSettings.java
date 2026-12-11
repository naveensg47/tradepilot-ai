package ai.tradepilot.backtest.research.search;

import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Strategy search settings, under {@code tradepilot.research} (Phase 3c, ADR-0030).
 *
 * @param maxYears longest history a search may use
 * @param holdoutPct newest share of the history kept unseen while choosing, then used to test
 * @param minTrainingTrades fewest training trades for a strategy to be considered at all
 * @param minHoldoutTrades fewest unseen-months trades for a "held up" verdict
 * @param keepPerFamily best strategies kept per instrument, style and setup family
 * @param keepSearches searches kept per account; older ones are deleted
 * @param playbookParts best strategies per market kind and candle size tried in combinations when
 *     building a regime playbook (ADR-0032); 0 turns playbooks off
 * @param weekendClosedSymbols instruments whose underlying market shuts at the weekend (gold)
 * @param styles what each trading style tries: candle sizes, time stop and point grids per
 *     instrument
 */
@ConfigurationProperties("tradepilot.research")
public record ResearchSettings(
    @DefaultValue("2") int maxYears,
    @DefaultValue("30") int holdoutPct,
    @DefaultValue("30") int minTrainingTrades,
    @DefaultValue("15") int minHoldoutTrades,
    @DefaultValue("2") int keepPerFamily,
    @DefaultValue("20") int keepSearches,
    @DefaultValue("3") int playbookParts,
    @DefaultValue("XAUTUSD") List<String> weekendClosedSymbols,
    Map<TradingStyle, StyleGrid> styles) {

  /** Validates the settings at startup. */
  public ResearchSettings {
    if (maxYears < 1 || maxYears > 5) {
      throw new IllegalArgumentException("tradepilot.research.max-years must be 1-5");
    }
    if (holdoutPct < 10 || holdoutPct > 50) {
      throw new IllegalArgumentException("tradepilot.research.holdout-pct must be 10-50");
    }
    if (minTrainingTrades < 5
        || minHoldoutTrades < 5
        || keepPerFamily < 1
        || keepSearches < 1
        || playbookParts < 0
        || playbookParts > 5) {
      throw new IllegalArgumentException("tradepilot.research limits are too small");
    }
    weekendClosedSymbols =
        weekendClosedSymbols == null ? List.of() : List.copyOf(weekendClosedSymbols);
    styles = styles == null || styles.isEmpty() ? defaultStyles() : Map.copyOf(styles);
  }

  /**
   * Every candle size any style uses, shortest first.
   *
   * @return candle sizes
   */
  public List<Timeframe> timeframes() {
    Set<Timeframe> all = new TreeSet<>();
    styles.values().forEach(g -> all.addAll(g.resolvedTimeframes()));
    return List.copyOf(all);
  }

  /**
   * The defaults, as in {@code application.yml}, for tests and when nothing is configured.
   *
   * @return settings
   */
  public static ResearchSettings defaults() {
    return new ResearchSettings(2, 30, 30, 15, 2, 20, 3, List.of("XAUTUSD"), null);
  }

  /** Point grids sized to the trader's targets: gold 8-10 points, BTC at least 200 points. */
  static Map<TradingStyle, StyleGrid> defaultStyles() {
    Map<TradingStyle, StyleGrid> styles = new EnumMap<>(TradingStyle.class);
    styles.put(
        TradingStyle.SCALP,
        new StyleGrid(
            List.of("5m", "15m"),
            12,
            Map.of(
                "BTCUSD", PointGrid.of(List.of(150, 200, 300), List.of(200, 300, 400)),
                "XAUTUSD", PointGrid.of(List.of(5, 8), List.of(8, 10, 12)))));
    styles.put(
        TradingStyle.INTRADAY,
        new StyleGrid(
            List.of("15m", "1h"),
            24,
            Map.of(
                "BTCUSD", PointGrid.of(List.of(300, 500), List.of(400, 600, 900)),
                "XAUTUSD", PointGrid.of(List.of(8, 12), List.of(12, 18, 25)))));
    styles.put(
        TradingStyle.SWING,
        new StyleGrid(
            List.of("1h", "4h"),
            60,
            Map.of(
                "BTCUSD", PointGrid.of(List.of(800, 1200), List.of(1500, 2500)),
                "XAUTUSD", PointGrid.of(List.of(20, 35), List.of(40, 70)))));
    return styles;
  }

  /**
   * What one trading style tries.
   *
   * @param timeframes candle sizes, for example {@code 5m, 15m}
   * @param timeStopBars candles a trade may stay open
   * @param points stop and target distances per instrument
   */
  public record StyleGrid(
      List<String> timeframes, int timeStopBars, Map<String, PointGrid> points) {

    /** Validates the grid. */
    public StyleGrid {
      if (timeframes == null || timeframes.isEmpty()) {
        throw new IllegalArgumentException("A trading style needs at least one candle size");
      }
      timeframes = List.copyOf(timeframes);
      timeframes.forEach(Timeframe::fromCode);
      if (timeStopBars < 1) {
        throw new IllegalArgumentException("timeStopBars must be at least 1");
      }
      points = points == null ? Map.of() : Map.copyOf(points);
    }

    /** The candle sizes as enums. */
    public List<Timeframe> resolvedTimeframes() {
      return timeframes.stream().map(Timeframe::fromCode).sorted().toList();
    }
  }

  /**
   * Stop and target distances to try, in price points.
   *
   * @param stops stop distances
   * @param targets target distances
   */
  public record PointGrid(List<BigDecimal> stops, List<BigDecimal> targets) {

    /** Validates the grid. */
    public PointGrid {
      if (stops == null || stops.isEmpty() || targets == null || targets.isEmpty()) {
        throw new IllegalArgumentException("A point grid needs stops and targets");
      }
      stops = List.copyOf(stops);
      targets = List.copyOf(targets);
      for (BigDecimal v : stops) {
        requirePositive(v);
      }
      for (BigDecimal v : targets) {
        requirePositive(v);
      }
    }

    /** A grid from whole numbers. */
    static PointGrid of(List<Integer> stops, List<Integer> targets) {
      return new PointGrid(
          stops.stream().map(BigDecimal::valueOf).toList(),
          targets.stream().map(BigDecimal::valueOf).toList());
    }

    private static void requirePositive(BigDecimal v) {
      if (v == null || v.signum() <= 0) {
        throw new IllegalArgumentException("Point distances must be positive");
      }
    }
  }
}
