package ai.tradepilot.backtest.pastday;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Stored practice rounds (ADR-0205). */
public interface PracticeRepository {

  /**
   * Stores a new round. When the day already has one, that one stays.
   *
   * @param round the round
   * @param at when it was started
   */
  void add(PracticeRound round, Instant at);

  /**
   * @param userId who practises
   * @param account the broker account
   * @return all rounds with their results, newest first
   */
  List<PracticeRound> rounds(UUID userId, String account);
}
