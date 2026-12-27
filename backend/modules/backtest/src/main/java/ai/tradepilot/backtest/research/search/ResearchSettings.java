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
import org.springframework.boot.context.properties.bind.ConstructorBinding;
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
 * @param trainingFolds consecutive parts the training months are cut into; a strategy must make
 *     money in most of them, not just overall (ADR-0067)
 * @param stressFactor costs are multiplied by this in the "survives higher costs" check
 * @param minEdgeConfidencePct share of bootstrap resamples of the unseen trades that must be
 *     positive for a "held up" verdict
 * @param maxLuckPct a "held up" verdict allows at most this chance, percent, that the best of all
 *     tries looks as strong by luck alone (ADR-0150)
 * @param costs per-instrument costs beyond the backtest's shared fees: own fee rates, spread,
 *     fast-market slippage, target fill rule and funding (ADR-0067)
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
    Map<TradingStyle, StyleGrid> styles,
    @DefaultValue("3") int trainingFolds,
    @DefaultValue("1.5") double stressFactor,
    @DefaultValue("70") double minEdgeConfidencePct,
    @DefaultValue("5") double maxLuckPct,
    Map<String, SymbolCosts> costs) {

  /** Validates the settings at startup; the constructor Spring binds to. */
  @ConstructorBinding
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
    if (trainingFolds < 1 || trainingFolds > 6 || stressFactor < 1 || stressFactor > 5) {
      throw new IllegalArgumentException(
          "tradepilot.research.training-folds must be 1-6 and stress-factor 1-5");
    }
    if (minEdgeConfidencePct < 50 || minEdgeConfidencePct > 99) {
      throw new IllegalArgumentException(
          "tradepilot.research.min-edge-confidence-pct must be 50-99");
    }
    if (maxLuckPct <= 0 || maxLuckPct > 50) {
      throw new IllegalArgumentException("tradepilot.research.max-luck-pct must be 0-50, not 0");
    }
    costs = costs == null || costs.isEmpty() ? defaultCosts() : Map.copyOf(costs);
  }

  /**
   * Settings before ADR-0067's checks, as older tests build them.
   *
   * @param maxYears longest history
   * @param holdoutPct unseen share
   * @param minTrainingTrades fewest training trades
   * @param minHoldoutTrades fewest unseen trades for "held up"
   * @param keepPerFamily kept per family
   * @param keepSearches searches kept
   * @param playbookParts playbook parts
   * @param weekendClosedSymbols weekend-closed instruments
   * @param styles style grids
   */
  public ResearchSettings(
      int maxYears,
      int holdoutPct,
      int minTrainingTrades,
      int minHoldoutTrades,
      int keepPerFamily,
      int keepSearches,
      int playbookParts,
      List<String> weekendClosedSymbols,
      Map<TradingStyle, StyleGrid> styles) {
    this(
        maxYears,
        holdoutPct,
        minTrainingTrades,
        minHoldoutTrades,
        keepPerFamily,
        keepSearches,
        playbookParts,
        weekendClosedSymbols,
        styles,
        3,
        1.5,
        70,
        5,
        null);
  }

  /**
   * An instrument's costs, falling back to {@link SymbolCosts#DEFAULT} when not configured.
   *
   * @param symbol instrument
   * @return its costs
   */
  public SymbolCosts costsFor(String symbol) {
    return costs.getOrDefault(symbol, SymbolCosts.DEFAULT);
  }

  /**
   * Costs as listed by Delta India on 2026-12-15 ({@code /v2/products}): BTC maker 0.02%, taker
   * 0.05%; Tether Gold maker and taker 0.01%. Spreads are typical quiet-market spreads, a little
   * wide on purpose.
   */
  static Map<String, SymbolCosts> defaultCosts() {
    return Map.of(
        "BTCUSD",
        new SymbolCosts(
            new BigDecimal("0.02"),
            new BigDecimal("0.05"),
            new BigDecimal("1.0"),
            0.05,
            1,
            new BigDecimal("0.01"),
            8),
        "XAUTUSD",
        new SymbolCosts(
            new BigDecimal("0.01"),
            new BigDecimal("0.01"),
            new BigDecimal("0.10"),
            0.05,
            1,
            new BigDecimal("0.01"),
            8));
  }

  /**
   * What one instrument's trades cost beyond the shared backtest fees (ADR-0067).
   *
   * @param makerFeePct maker fee, percent; {@code null} uses the backtest's shared rate
   * @param takerFeePct taker fee, percent; {@code null} uses the backtest's shared rate
   * @param spreadPoints full bid-ask spread, points; each market fill pays half
   * @param stopSlipAtr extra stop slippage as a fraction of the average true range
   * @param targetThroughTicks ticks the price must trade beyond a target to fill it
   * @param fundingFallbackPct funding charged per settlement, percent, when no funding history is
   *     stored (charged to both sides, so a missing history never flatters)
   * @param fundingHours hours between funding settlements (8 on Delta: 00:00, 08:00, 16:00 UTC)
   */
  public record SymbolCosts(
      BigDecimal makerFeePct,
      BigDecimal takerFeePct,
      BigDecimal spreadPoints,
      double stopSlipAtr,
      int targetThroughTicks,
      BigDecimal fundingFallbackPct,
      Integer fundingHours) {

    /** Shared fees, no spread, slippage only from the shared setting, 0.01% funding. */
    public static final SymbolCosts DEFAULT =
        new SymbolCosts(null, null, BigDecimal.ZERO, 0.05, 1, new BigDecimal("0.01"), 8);

    /** Fills in zeros and rejects negative values. */
    public SymbolCosts {
      spreadPoints = spreadPoints == null ? BigDecimal.ZERO : spreadPoints;
      fundingFallbackPct = fundingFallbackPct == null ? BigDecimal.ZERO : fundingFallbackPct;
      fundingHours = fundingHours == null ? 8 : fundingHours;
      if (fundingHours < 1 || fundingHours > 24) {
        throw new IllegalArgumentException("fundingHours must be 1-24");
      }
      if (spreadPoints.signum() < 0
          || fundingFallbackPct.signum() < 0
          || stopSlipAtr < 0
          || targetThroughTicks < 0
          || (makerFeePct != null && makerFeePct.signum() < 0)
          || (takerFeePct != null && takerFeePct.signum() < 0)) {
        throw new IllegalArgumentException("Research costs must not be negative");
      }
    }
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
    return new ResearchSettings(
        2, 30, 30, 15, 2, 20, 3, List.of("XAUTUSD"), null, 3, 1.5, 70, 5, null);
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
