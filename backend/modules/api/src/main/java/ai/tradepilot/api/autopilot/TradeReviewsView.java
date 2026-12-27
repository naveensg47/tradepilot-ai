package ai.tradepilot.api.autopilot;

import ai.tradepilot.api.market.Decimals;
import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.signal.tradereview.ClosedTrade;
import ai.tradepilot.signal.tradereview.TradeLessons;
import ai.tradepilot.signal.tradereview.TradePatterns;
import ai.tradepilot.signal.tradereview.TradeReview;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * What the autopilot learned from its closed trades (ADR-0135).
 *
 * @param enabled whether new reviews are written
 * @param days days looked back over
 * @param patterns what keeps repeating, per market
 * @param reviews one per closed trade, newest first
 */
public record TradeReviewsView(
    boolean enabled, int days, List<Pattern> patterns, List<Review> reviews) {

  /**
   * Something that happened several times on one market.
   *
   * @param symbol the market
   * @param text one plain sentence
   */
  public record Pattern(String symbol, String text) {}

  /**
   * One trade's review.
   *
   * @param tradeId the trade
   * @param symbol market
   * @param direction LONG or SHORT
   * @param closedAt when it ended
   * @param pnl result after fees
   * @param venue the Delta account the trade was on (ADR-0153)
   * @param byAi whether the AI wrote it
   * @param cause main cause in plain words, or {@code null}
   * @param wentRight what went right, or {@code null}
   * @param wentWrong what went wrong, or {@code null}
   * @param lesson the lesson, or {@code null}
   * @param unavailable why the AI has not written it, or {@code null}
   * @param best furthest in its favour while open, in points, or {@code null}
   * @param worst furthest against it while open, in points, or {@code null}
   * @param after what the price did after the exit, or {@code null} until it was followed
   */
  public record Review(
      long tradeId,
      String symbol,
      String direction,
      Instant closedAt,
      String pnl,
      ExchangeVenue venue,
      boolean byAi,
      String cause,
      String wentRight,
      String wentWrong,
      String lesson,
      String unavailable,
      String best,
      String worst,
      String after) {}

  /** Builds the view. */
  static TradeReviewsView from(
      boolean enabled,
      int days,
      List<TradeReview> reviews,
      Map<Long, ExchangeVenue> venues,
      long followHours) {
    List<Pattern> patterns =
        reviews.stream().collect(Collectors.groupingBy(r -> r.trade().symbol())).entrySet().stream()
            .sorted(Map.Entry.comparingByKey())
            .flatMap(e ->
                TradePatterns.of(e.getValue(), followHours).stream()
                    .map(text -> new Pattern(e.getKey(), text)))
            .toList();
    return new TradeReviewsView(
        enabled, days, patterns, reviews.stream().map(r -> review(r, venues)).toList());
  }

  private static Review review(TradeReview r, Map<Long, ExchangeVenue> venues) {
    ClosedTrade t = r.trade();
    return new Review(
        t.id(),
        t.symbol(),
        t.direction().name(),
        t.closedAt(),
        Decimals.text(t.pnl()),
        venues.getOrDefault(t.id(), ExchangeVenue.TESTNET),
        r.byAi(),
        r.cause() == null ? null : r.cause().text(),
        r.wentRight(),
        r.wentWrong(),
        r.lesson(),
        r.unavailable(),
        Decimals.text(r.best()),
        Decimals.text(r.worst()),
        TradeLessons.afterText(r));
  }
}
