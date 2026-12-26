package ai.tradepilot.signal.tradereview;

import ai.tradepilot.analysis.tradereview.TradeCause;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

/**
 * The review of one closed trade (ADR-0135).
 *
 * <p><b>Table {@code trade_review}</b> (Flyway V73). Why it exists: the autopilot should learn from
 * each trade it closes, so what the AI thinks of it and what the price really did are kept, shown
 * to the trader and given to the next reads. One row per trade.
 *
 * @param trade the trade reviewed (read from table {@code trade}, not stored again)
 * @param reviewedAt when it was written
 * @param byAi {@code true} when the AI wrote it; {@code false} when only the measurements are there
 * @param cause main cause, {@code null} without the AI
 * @param wentRight what went right, {@code null} without the AI
 * @param wentWrong what went wrong, {@code null} without the AI
 * @param lesson the lesson, {@code null} without the AI
 * @param unavailable why the AI did not write it, or {@code null}
 * @param best furthest in its favour while open, in points, or {@code null} when not measured
 * @param worst furthest against it while open, in points, or {@code null} when not measured
 * @param after what the price did after the exit, or {@code null} until it was followed
 * @param facts the facts the AI was given
 * @param promptVersion version of the instructions
 * @param aiModel model, or {@code null}
 * @param inputTokens prompt tokens billed
 * @param outputTokens answer tokens billed
 */
public record TradeReview(
    ClosedTrade trade,
    Instant reviewedAt,
    boolean byAi,
    TradeCause cause,
    String wentRight,
    String wentWrong,
    String lesson,
    String unavailable,
    BigDecimal best,
    BigDecimal worst,
    PricePath.After after,
    String facts,
    String promptVersion,
    String aiModel,
    long inputTokens,
    long outputTokens) {

  /** Requires the trade and the time. */
  public TradeReview {
    Objects.requireNonNull(trade, "trade");
    Objects.requireNonNull(reviewedAt, "reviewedAt");
  }
}
