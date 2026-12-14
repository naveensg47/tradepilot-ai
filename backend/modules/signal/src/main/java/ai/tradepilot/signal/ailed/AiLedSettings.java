package ai.tradepilot.signal.ailed;

import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.signal.filter.BusyHoursSettings.Session;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of the AI's own read (ADR-0037, ADR-0039), bound from {@code
 * tradepilot.signal.ai-led.*}.
 *
 * @param enabled {@code false} goes back to asking the AI only about code candidates (ADR-0029)
 * @param symbols instruments the AI reads itself; empty means every followed instrument
 * @param every how often the AI reads an instrument in quiet hours (aligned to the clock); ready
 *     trades cover the time between reads
 * @param fastEvery how often it reads during the fast windows (market opens)
 * @param fastWindows the busiest hours, in each city's own time (London and New York opens)
 * @param bigCandleAtr a candle at least this many average ranges tall triggers a read at once
 * @param baseTimeframe the candle size the reads run on (the entry chart)
 * @param contextTimeframes bigger candle sizes the AI also reads (direction, levels, setup)
 * @param budgetShare share of the daily AI budget these reads may use, so code candidates can still
 *     be judged late in the day
 * @param minFirstTargetPoints smallest first target (TP1) worth a trade per instrument, in price
 *     points; covers the round-trip costs with something left over
 * @param costPoints round-trip trading costs per instrument in price points (fees, tax, slippage),
 *     told to the AI so its targets pay more than the costs
 * @param tp1CostMultiple every trade's TP1 is at least this many times the costs from the entry
 *     (ADR-0044); 0 turns the floor off
 * @param everyBySymbol instruments read at their own fixed interval, without the fast windows
 *     (ADR-0053: Bitcoin hourly, so gold keeps its 5-minute reads in the market opens)
 * @param openReserveDollars dollars of the daily AI budget kept back for each fast window still
 *     ahead today (UTC day): reads outside the windows stop before eating into it (ADR-0053)
 */
@ConfigurationProperties("tradepilot.signal.ai-led")
public record AiLedSettings(
    @DefaultValue("true") boolean enabled,
    @DefaultValue("XAUTUSD") List<String> symbols,
    @DefaultValue("30m") Duration every,
    @DefaultValue("5m") Duration fastEvery,
    List<Session> fastWindows,
    @DefaultValue("1.5") double bigCandleAtr,
    @DefaultValue("5m") String baseTimeframe,
    @DefaultValue("4h,1h,15m") List<String> contextTimeframes,
    @DefaultValue("0.9") BigDecimal budgetShare,
    Map<String, BigDecimal> minFirstTargetPoints,
    Map<String, BigDecimal> costPoints,
    @DefaultValue("2") BigDecimal tp1CostMultiple,
    Map<String, Duration> everyBySymbol,
    @DefaultValue("1") BigDecimal openReserveDollars) {

  /** Validates the settings and copies the collections. */
  public AiLedSettings {
    symbols = symbols == null ? List.of() : List.copyOf(symbols);
    fastWindows =
        fastWindows == null || fastWindows.isEmpty() ? defaultWindows() : List.copyOf(fastWindows);
    contextTimeframes = contextTimeframes == null ? List.of() : List.copyOf(contextTimeframes);
    contextTimeframes.forEach(Timeframe::fromCode);
    Timeframe.fromCode(baseTimeframe == null ? "5m" : baseTimeframe);
    baseTimeframe = baseTimeframe == null ? "5m" : baseTimeframe;
    minFirstTargetPoints =
        minFirstTargetPoints == null ? Map.of() : Map.copyOf(minFirstTargetPoints);
    costPoints = costPoints == null ? Map.of() : Map.copyOf(costPoints);
    everyBySymbol = everyBySymbol == null ? Map.of() : Map.copyOf(everyBySymbol);
    openReserveDollars = openReserveDollars == null ? BigDecimal.ZERO : openReserveDollars;
    if (openReserveDollars.signum() < 0) {
      throw new IllegalArgumentException("ai-led.open-reserve-dollars must not be negative");
    }
    everyBySymbol.forEach((symbol, step) -> {
      if (step.compareTo(Duration.ofMinutes(1)) < 0) {
        throw new IllegalArgumentException(
            "ai-led.every-by-symbol." + symbol + " must be at least 1 minute");
      }
    });
    tp1CostMultiple = tp1CostMultiple == null ? BigDecimal.ZERO : tp1CostMultiple;
    if (tp1CostMultiple.signum() < 0) {
      throw new IllegalArgumentException("ai-led.tp1-cost-multiple must not be negative");
    }
    if (every == null || every.compareTo(Duration.ofMinutes(1)) < 0) {
      throw new IllegalArgumentException("ai-led.every must be at least 1 minute");
    }
    if (fastEvery == null || fastEvery.compareTo(Duration.ofMinutes(1)) < 0) {
      throw new IllegalArgumentException("ai-led.fast-every must be at least 1 minute");
    }
    if (budgetShare == null
        || budgetShare.signum() <= 0
        || budgetShare.compareTo(BigDecimal.ONE) > 0) {
      throw new IllegalArgumentException("ai-led.budget-share must be above 0 and at most 1");
    }
  }

  /**
   * The defaults: on for gold, every 5 minutes in the London and New York opens and every 30
   * minutes otherwise, at once on a candle 1.5 average ranges tall, reading 4h, 1h and 15m around
   * the 5m chart, up to 90% of the budget, gold TP1 at least 5 points with about 3 points of costs.
   *
   * @return the settings
   */
  public static AiLedSettings defaults() {
    return new AiLedSettings(
        true,
        List.of("XAUTUSD"),
        Duration.ofMinutes(30),
        Duration.ofMinutes(5),
        List.of(),
        1.5,
        "5m",
        List.of("4h", "1h", "15m"),
        new BigDecimal("0.9"),
        Map.of("XAUTUSD", BigDecimal.valueOf(5), "BTCUSD", BigDecimal.valueOf(100)),
        Map.of("XAUTUSD", BigDecimal.valueOf(3), "BTCUSD", BigDecimal.valueOf(60)),
        BigDecimal.TWO,
        Map.of(),
        BigDecimal.ONE);
  }

  /**
   * The AI's own read off: the pipeline behaves as before ADR-0037.
   *
   * @return the settings
   */
  public static AiLedSettings off() {
    return new AiLedSettings(
        false,
        List.of(),
        Duration.ofMinutes(15),
        Duration.ofMinutes(5),
        List.of(),
        1.5,
        "5m",
        List.of(),
        BigDecimal.ONE,
        Map.of(),
        Map.of(),
        BigDecimal.ZERO,
        Map.of(),
        BigDecimal.ZERO);
  }

  /**
   * The London open (07:00-10:00) and the New York open (08:00-11:30), each in its own city's time,
   * Monday to Friday.
   */
  static List<Session> defaultWindows() {
    Set<DayOfWeek> weekdays = EnumSet.range(DayOfWeek.MONDAY, DayOfWeek.FRIDAY);
    return List.of(
        new Session(
            "London open",
            ZoneId.of("Europe/London"),
            LocalTime.of(7, 0),
            LocalTime.of(10, 0),
            weekdays),
        new Session(
            "New York open",
            ZoneId.of("America/New_York"),
            LocalTime.of(8, 0),
            LocalTime.of(11, 30),
            weekdays));
  }

  /**
   * Is this instrument read by the AI itself?
   *
   * @param symbol instrument symbol
   * @return {@code true} when on and the instrument is listed (or the list is empty)
   */
  public boolean covers(String symbol) {
    return enabled && (symbols.isEmpty() || symbols.contains(symbol));
  }

  /**
   * The entry chart's candle size.
   *
   * @return the timeframe
   */
  /**
   * The fixed read interval of an instrument that does not follow the fast windows (ADR-0053), so a
   * second instrument can be read without eating the budget the gold market opens need.
   *
   * @param symbol instrument symbol
   * @return its own interval, or empty to follow {@code every} and the fast windows
   */
  public Optional<Duration> everyOf(String symbol) {
    return Optional.ofNullable(everyBySymbol.get(symbol));
  }

  public Timeframe base() {
    return Timeframe.fromCode(baseTimeframe);
  }

  /**
   * The bigger candle sizes read around the entry chart.
   *
   * @return timeframes, biggest first as configured
   */
  public List<Timeframe> context() {
    return contextTimeframes.stream().map(Timeframe::fromCode).toList();
  }

  /**
   * Smallest first target for one instrument.
   *
   * @param symbol instrument symbol
   * @return points, or {@code null} when none is set
   */
  public BigDecimal minFirstTargetOf(String symbol) {
    return minFirstTargetPoints.get(symbol);
  }

  /**
   * Round-trip costs for one instrument.
   *
   * @param symbol instrument symbol
   * @return points, or {@code null} when not set
   */
  public BigDecimal costOf(String symbol) {
    return costPoints.get(symbol);
  }

  /**
   * The smallest first target of an instrument: its costs times {@code tp1CostMultiple} (ADR-0044).
   *
   * @param symbol instrument symbol
   * @return price points, or {@code null} without costs or with the floor off
   */
  public BigDecimal firstTargetFloorOf(String symbol) {
    BigDecimal cost = costPoints.get(symbol);
    if (cost == null || tp1CostMultiple.signum() == 0) {
      return null;
    }
    return cost.multiply(tp1CostMultiple);
  }
}
