package ai.tradepilot.signal.tradeopinion;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Port: running trades of fixed rules and the AI's opinions on them (ADR-0175). */
public interface TradeOpinionRepository {

  /**
   * The next running trade without an opinion: the newest one, or else one the AI could not answer
   * for and was last asked about before {@code retryBefore}. Trades the AI was asked about before
   * their entry are never returned.
   *
   * @param userId whose trades
   * @param openedSince oldest entry time
   * @param retryBefore a failed opinion is asked for again when its last try is older than this
   * @return the trade, or empty when all are done
   */
  Optional<RuleTrade> next(UUID userId, Instant openedSince, Instant retryBefore);

  /**
   * Stores an opinion, or a failed try. A written opinion is never replaced.
   *
   * @param opinion the opinion
   * @param facts what the AI was given
   * @param promptVersion version of the instructions
   */
  void save(TradeOpinion opinion, String facts, String promptVersion);

  /**
   * The opinion on the trade made from a decision.
   *
   * @param userId whose trade
   * @param decisionId the decision
   * @return the opinion or failed try, or empty when the AI was not asked
   */
  Optional<TradeOpinion> find(UUID userId, long decisionId);

  /**
   * Whether an opinion on the trade made from a decision is still to come.
   *
   * @param userId whose trade
   * @param decisionId the decision
   * @param openedSince oldest entry time that still gets one
   * @return {@code true} while the AI will be asked (again)
   */
  boolean waiting(UUID userId, long decisionId, Instant openedSince);
}
