package ai.tradepilot.signal.secondlook;

import ai.tradepilot.analysis.secondlook.SecondLookVerdict;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Did the second look help (ADR-0134)? Per market, how the trades it let through and the ones it
 * skipped turned out by the same rule, in points after costs.
 *
 * @param since start of the period
 * @param days days counted
 * @param markets one line per market, by symbol
 * @param skipped skipped trades, newest first
 */
public record SecondLookReport(
    Instant since, int days, List<Market> markets, List<SecondLook> skipped) {

  /** Skipped trades listed. */
  static final int SHOWN = 10;

  /**
   * One market.
   *
   * @param symbol instrument
   * @param entered trades the AI confirmed
   * @param skipped trades the AI skipped
   * @param unanswered trades entered without an answer
   * @param averageWaitMillis average wait before the entry or skip
   */
  public record Market(
      String symbol, Group entered, Group skipped, int unanswered, long averageWaitMillis) {}

  /**
   * Trades with the same verdict.
   *
   * @param total how many
   * @param won first target came first
   * @param lost stop came first
   * @param ranOut neither came in time
   * @param points sum in price points per unit after costs, of the decided ones
   */
  public record Group(int total, int won, int lost, int ranOut, BigDecimal points) {}

  /**
   * Builds the report.
   *
   * @param looks the looks, newest first
   * @param since start of the period
   * @param days days counted
   * @param costOf round-trip costs per market in points, {@code null} when unknown
   * @return the report
   */
  public static SecondLookReport of(
      List<SecondLook> looks, Instant since, int days, Function<String, BigDecimal> costOf) {
    Map<String, List<SecondLook>> bySymbol =
        looks.stream()
            .collect(Collectors.groupingBy(SecondLook::symbol, TreeMap::new, Collectors.toList()));
    List<Market> markets =
        bySymbol.entrySet().stream()
            .map(e -> {
              List<SecondLook> all = e.getValue();
              BigDecimal known = costOf.apply(e.getKey());
              BigDecimal cost = known == null ? BigDecimal.ZERO : known;
              return new Market(
                  e.getKey(),
                  group(all, SecondLookVerdict.ENTER, cost),
                  group(all, SecondLookVerdict.SKIP, cost),
                  (int)
                      all.stream().filter(l -> l.verdict() == SecondLookVerdict.NO_ANSWER).count(),
                  Math.round(all.stream().mapToLong(SecondLook::waitedMillis).average().orElse(0)));
            })
            .toList();
    return new SecondLookReport(
        since,
        days,
        markets,
        looks.stream().filter(l -> l.verdict() == SecondLookVerdict.SKIP).limit(SHOWN).toList());
  }

  /** Adds up the looks with one verdict. */
  private static Group group(List<SecondLook> all, SecondLookVerdict verdict, BigDecimal cost) {
    List<SecondLook> these = all.stream().filter(l -> l.verdict() == verdict).toList();
    BigDecimal points =
        these.stream()
            .filter(l -> l.outcome() != null)
            .map(l -> l.points().subtract(cost))
            .reduce(BigDecimal.ZERO, BigDecimal::add);
    return new Group(
        these.size(),
        count(these, SecondLookOutcome.TARGET),
        count(these, SecondLookOutcome.STOP),
        count(these, SecondLookOutcome.RAN_OUT),
        points);
  }

  /** How many ended this way. */
  private static int count(List<SecondLook> looks, SecondLookOutcome outcome) {
    return (int) looks.stream().filter(l -> l.outcome() == outcome).count();
  }
}
