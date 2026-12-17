package ai.tradepilot.journal.execution;

import ai.tradepilot.journal.execution.ExecutionQualityReport.Line;
import ai.tradepilot.journal.execution.ExecutionQualityReport.Order;
import ai.tradepilot.journal.execution.ExecutionQualityReport.Reason;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Turns the account's orders into the execution quality report (ADR-0063). A pure function: the
 * same trades always give the same report, so every number is unit-tested by hand.
 */
public final class ExecutionQualityCalculator {

  /** Orders listed in the detail table. */
  public static final int RECENT_ROWS = 20;

  /** Reject reasons listed. */
  static final int TOP_REASONS = 5;

  /** Account mode that sends real orders. */
  public static final String EXCHANGE = "EXCHANGE";

  /** Account mode that sends none. */
  public static final String PAPER = "PAPER";

  /** Key of trade-map entries in the source split. */
  public static final String READY_TRADE = "READY_TRADE";

  /** Key of reads that entered at once in the source split. */
  public static final String READ = "READ";

  /** Statuses of an entry that ended without filling. */
  private static final Set<String> ENDED_UNFILLED = Set.of("EXPIRED", "CANCELLED");

  /** Statuses of an order still waiting. */
  private static final Set<String> WAITING = Set.of("PLACING", "UNCONFIRMED", "WAITING_FOR_ENTRY");

  private ExecutionQualityCalculator() {}

  /**
   * Builds the report.
   *
   * @param since start of the period, or {@code null} for all time
   * @param trades the period's orders, any order
   * @return the report
   */
  public static ExecutionQualityReport compute(Instant since, List<ExecutionTrade> trades) {
    return compute(since, trades, EXCHANGE, 0);
  }

  /**
   * Builds the report for an account in a known mode (R10).
   *
   * @param since start of the period, or {@code null} for all time
   * @param trades the period's orders, any order
   * @param mode the account's trading mode now
   * @param filledFromEarlier entries filled in the period from orders sent before it
   * @return the report
   */
  public static ExecutionQualityReport compute(
      Instant since, List<ExecutionTrade> trades, String mode, int filledFromEarlier) {
    List<ExecutionTrade> filled = trades.stream().filter(ExecutionTrade::filled).toList();
    List<Long> toSend =
        trades.stream()
            .map(ExecutionQualityCalculator::signalToSend)
            .filter(java.util.Objects::nonNull)
            .toList();
    List<Long> toFill =
        filled.stream()
            .map(ExecutionQualityCalculator::sendToFill)
            .filter(java.util.Objects::nonNull)
            .toList();
    List<Double> slipR =
        filled.stream()
            .map(ExecutionQualityCalculator::slippageR)
            .filter(java.util.Objects::nonNull)
            .toList();
    long betterOrEqual = filled.stream().filter(t -> slippagePoints(t) <= 0).count();
    List<ExecutionTrade> closedWithFees =
        trades.stream().filter(t -> "CLOSED".equals(t.status()) && t.fees() != null).toList();
    BigDecimal totalFees =
        closedWithFees.stream().map(ExecutionTrade::fees).reduce(BigDecimal.ZERO, BigDecimal::add);
    List<Double> feesR =
        closedWithFees.stream()
            .filter(t -> t.riskAmount() != null && t.riskAmount().signum() > 0)
            .map(t -> t.fees().doubleValue() / t.riskAmount().doubleValue())
            .toList();
    int unfilled = (int) trades.stream().filter(ExecutionQualityCalculator::endedUnfilled).count();
    int feesUnknown =
        (int) trades.stream().filter(t -> "CLOSED".equals(t.status()) && t.fees() == null).count();
    return new ExecutionQualityReport(
        since,
        trades.size(),
        count(trades, "REJECTED"),
        filled.size(),
        unfilled,
        (int) trades.stream().filter(t -> WAITING.contains(t.status())).count(),
        pct(filled.size(), filled.size() + unfilled),
        average(slipR),
        filled.isEmpty() ? null : round(100.0 * betterOrEqual / filled.size()),
        percentile(toSend, 50),
        percentile(toSend, 90),
        percentile(toFill, 50),
        percentile(toFill, 90),
        totalFees,
        average(feesR),
        topReasons(trades),
        lines(trades, ExecutionTrade::symbol, true),
        lines(trades, t -> t.fromReadyTrade() ? READY_TRADE : READ, false),
        recent(trades),
        mode,
        !(PAPER.equals(mode) && trades.isEmpty()),
        feesUnknown,
        filledFromEarlier);
  }

  /**
   * Slippage of a filled entry in points: positive when the fill was worse than planned.
   *
   * @param t a filled trade
   * @return points against the trade
   */
  static double slippagePoints(ExecutionTrade t) {
    return t.entryPrice().subtract(t.plannedEntry()).doubleValue() * t.sign();
  }

  /** Slippage in R (planned distance to the stop), or {@code null} without a distance. */
  static Double slippageR(ExecutionTrade t) {
    double risk = t.plannedEntry().subtract(t.stopPrice()).abs().doubleValue();
    return risk > 0 ? slippagePoints(t) / risk : null;
  }

  /** Seconds from the signal to the order, or {@code null}. */
  private static Long signalToSend(ExecutionTrade t) {
    return t.decidedAt() == null ? null : seconds(t.decidedAt(), t.createdAt());
  }

  /** Seconds from the order to the fill being seen, or {@code null}. */
  private static Long sendToFill(ExecutionTrade t) {
    return t.openedAt() == null ? null : seconds(t.createdAt(), t.openedAt());
  }

  /** Whole seconds between two times, never negative. */
  private static long seconds(Instant from, Instant to) {
    return Math.max(0, Duration.between(from, to).toSeconds());
  }

  /** {@code true} for an entry that ended with nothing filled. */
  private static boolean endedUnfilled(ExecutionTrade t) {
    return ENDED_UNFILLED.contains(t.status()) && t.filledContracts() == 0;
  }

  /** Counts trades with a status. */
  private static int count(List<ExecutionTrade> trades, String status) {
    return (int) trades.stream().filter(t -> status.equals(t.status())).count();
  }

  /** The most common reasons orders were rejected. */
  private static List<Reason> topReasons(List<ExecutionTrade> trades) {
    Map<String, Long> counts =
        trades.stream()
            .filter(t -> "REJECTED".equals(t.status()))
            .collect(
                Collectors.groupingBy(
                    t -> t.note() == null || t.note().isBlank() ? "No reason stored" : t.note(),
                    LinkedHashMap::new,
                    Collectors.counting()));
    return counts.entrySet().stream()
        .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
        .limit(TOP_REASONS)
        .map(e -> new Reason(e.getKey(), e.getValue().intValue()))
        .toList();
  }

  /** One line per group, sorted by key. */
  private static List<Line> lines(
      List<ExecutionTrade> trades, Function<ExecutionTrade, String> key, boolean withPoints) {
    Map<String, List<ExecutionTrade>> groups =
        trades.stream().collect(Collectors.groupingBy(key, TreeMap::new, Collectors.toList()));
    List<Line> lines = new ArrayList<>();
    groups.forEach((k, group) -> {
      List<ExecutionTrade> filled = group.stream().filter(ExecutionTrade::filled).toList();
      List<Double> points =
          filled.stream().map(ExecutionQualityCalculator::slippagePoints).toList();
      int unfilled = (int) group.stream().filter(ExecutionQualityCalculator::endedUnfilled).count();
      lines.add(
          new Line(
              k,
              group.size(),
              filled.size(),
              unfilled,
              count(group, "REJECTED"),
              pct(filled.size(), filled.size() + unfilled),
              withPoints ? average(points) : null,
              withPoints ? median(points) : null,
              withPoints && !points.isEmpty()
                  ? round(points.stream().mapToDouble(Double::doubleValue).max().orElse(0))
                  : null,
              average(
                  filled.stream()
                      .map(ExecutionQualityCalculator::slippageR)
                      .filter(java.util.Objects::nonNull)
                      .toList())));
    });
    return lines;
  }

  /** The newest orders for the detail table. */
  private static List<Order> recent(List<ExecutionTrade> trades) {
    return trades.stream()
        .sorted(
            Comparator.comparing(ExecutionTrade::createdAt)
                .thenComparing(ExecutionTrade::id)
                .reversed())
        .limit(RECENT_ROWS)
        .map(t ->
            new Order(
                t.id(),
                t.symbol(),
                t.fromReadyTrade() ? READY_TRADE : READ,
                t.status(),
                t.createdAt(),
                t.plannedEntry(),
                t.entryPrice(),
                t.filled() ? round(slippagePoints(t)) : null,
                t.filled() && slippageR(t) != null ? round(slippageR(t)) : null,
                signalToSend(t),
                t.filled() ? sendToFill(t) : null,
                t.note()))
        .toList();
  }

  /** A share in percent to two decimals, or {@code null} when the whole is zero. */
  private static Double pct(int part, int whole) {
    return whole == 0 ? null : round(100.0 * part / whole);
  }

  /** Average to two decimals, or {@code null} when empty. */
  static Double average(List<Double> values) {
    return values.isEmpty()
        ? null
        : round(values.stream().mapToDouble(Double::doubleValue).average().orElse(0));
  }

  /** Median to two decimals, or {@code null} when empty. */
  static Double median(List<Double> values) {
    if (values.isEmpty()) {
      return null;
    }
    List<Double> sorted = values.stream().sorted().toList();
    int n = sorted.size();
    double m = n % 2 == 1 ? sorted.get(n / 2) : (sorted.get(n / 2 - 1) + sorted.get(n / 2)) / 2;
    return round(m);
  }

  /**
   * The nearest-rank percentile of whole seconds, or {@code null} when empty.
   *
   * @param values values
   * @param p percentile, 1 to 100
   * @return the value at that rank
   */
  static Long percentile(List<Long> values, int p) {
    if (values.isEmpty()) {
      return null;
    }
    List<Long> sorted = values.stream().sorted().toList();
    int rank = (int) Math.ceil(p / 100.0 * sorted.size());
    return sorted.get(Math.max(0, rank - 1));
  }

  /** Rounds to two decimals. */
  private static double round(double v) {
    return Math.round(v * 100) / 100.0;
  }
}
