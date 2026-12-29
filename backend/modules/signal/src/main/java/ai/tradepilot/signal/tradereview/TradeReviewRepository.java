package ai.tradepilot.signal.tradereview;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Port: closed trades and their reviews (ADR-0135). */
public interface TradeReviewRepository {

  /**
   * The next trade to review: the newest one closed since {@code since} without a review, or else
   * one whose review the AI could not write and that was last tried before {@code retryBefore}.
   *
   * @param userId whose trades
   * @param since oldest close time
   * @param retryBefore a failed review is tried again when its last try is older than this
   * @param maxAttempts tries after which a review stays without the AI
   * @return the trade, or empty when all are done
   */
  Optional<ClosedTrade> nextToReview(
      UUID userId, Instant since, Instant retryBefore, int maxAttempts);

  /**
   * What happened to a trade, step by step.
   *
   * @param tradeId the trade
   * @return its audit log, oldest first
   */
  List<Step> steps(long tradeId);

  /**
   * One line of a trade's audit log.
   *
   * @param at when
   * @param text what
   */
  record Step(Instant at, String text) {}

  /**
   * Stores a review, or replaces one the AI had not written. Tokens add up over the tries.
   *
   * @param review the review
   */
  void save(TradeReview review);

  /**
   * Reviews whose time after the exit is over but not measured yet.
   *
   * @param closedAfter only trades closed after this
   * @param closedBefore only trades closed before this
   * @return the reviews
   */
  List<TradeReview> findToFollow(Instant closedAfter, Instant closedBefore);

  /**
   * Stores what the price did after the exit.
   *
   * @param tradeId the trade
   * @param after the result
   * @param at when it was measured
   */
  void saveAfter(long tradeId, PricePath.After after, Instant at);

  /**
   * Reviews of trades closed since a moment, newest close first.
   *
   * @param userId whose trades
   * @param since oldest close time
   * @return the reviews
   */
  List<TradeReview> findSince(UUID userId, Instant since);
}
