package ai.tradepilot.api.insights;

import ai.tradepilot.api.market.Decimals;
import ai.tradepilot.signal.secondlook.SecondLook;
import ai.tradepilot.signal.secondlook.SecondLookReport;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.function.Function;

/**
 * The second looks as the Autopilot page shows them (ADR-0134).
 *
 * @param enabled whether waiting trades get a second look
 * @param days days counted
 * @param markets one line per market
 * @param skipped skipped trades, newest first
 */
public record SecondLooksView(
    boolean enabled, int days, List<MarketView> markets, List<SkippedView> skipped) {

  /**
   * One market.
   *
   * @param symbol instrument
   * @param entered trades the AI confirmed
   * @param skipped trades the AI skipped
   * @param unanswered trades entered without an answer
   * @param averageWaitSeconds average wait for the look, one decimal
   */
  public record MarketView(
      String symbol,
      GroupView entered,
      GroupView skipped,
      int unanswered,
      String averageWaitSeconds) {}

  /**
   * Trades with the same verdict.
   *
   * @param total how many
   * @param won first target came first
   * @param lost stop came first
   * @param ranOut neither came in time
   * @param points sum in price points after costs, a decimal string
   */
  public record GroupView(int total, int won, int lost, int ranOut, String points) {

    /** Converts a group. */
    static GroupView from(SecondLookReport.Group g) {
      return new GroupView(g.total(), g.won(), g.lost(), g.ranOut(), pointsText(g.points()));
    }
  }

  /**
   * One skipped trade.
   *
   * @param id the look
   * @param symbol instrument
   * @param direction LONG or SHORT
   * @param at when the price reached the entry
   * @param entry the entry price
   * @param reason why the AI skipped it
   * @param outcome TARGET, STOP or RAN_OUT; {@code null} while it is followed
   * @param points what it would have made after costs; {@code null} while it is followed
   */
  public record SkippedView(
      long id,
      String symbol,
      String direction,
      Instant at,
      String entry,
      String reason,
      String outcome,
      String points) {}

  /**
   * Builds the view.
   *
   * @param enabled whether the look is on
   * @param report the report
   * @param costOf round-trip costs per market in points
   * @return the view
   */
  static SecondLooksView from(
      boolean enabled, SecondLookReport report, Function<String, BigDecimal> costOf) {
    return new SecondLooksView(
        enabled,
        report.days(),
        report.markets().stream()
            .map(m ->
                new MarketView(
                    m.symbol(),
                    GroupView.from(m.entered()),
                    GroupView.from(m.skipped()),
                    m.unanswered(),
                    BigDecimal.valueOf(m.averageWaitMillis(), 3)
                        .setScale(1, RoundingMode.HALF_UP)
                        .toPlainString()))
            .toList(),
        report.skipped().stream().map(l -> skipped(l, costOf.apply(l.symbol()))).toList());
  }

  /** Converts one skipped trade. */
  private static SkippedView skipped(SecondLook l, BigDecimal cost) {
    return new SkippedView(
        l.id(),
        l.symbol(),
        l.direction().name(),
        l.lookedAt(),
        Decimals.text(l.entry()),
        l.reason(),
        l.outcome() == null ? null : l.outcome().name(),
        l.points() == null
            ? null
            : pointsText(l.points().subtract(cost == null ? BigDecimal.ZERO : cost)));
  }

  /** Points with one decimal. */
  private static String pointsText(BigDecimal value) {
    return Decimals.text(value.setScale(1, RoundingMode.HALF_UP));
  }
}
