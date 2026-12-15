package ai.tradepilot.backtest.research.health;

import java.util.List;
import java.util.UUID;

/** Storage of health checks (table {@code strategy_health}, ADR-0067). */
public interface StrategyHealthRepository {

  /**
   * Stores a check.
   *
   * @param userId owner
   * @param check the check (its id is ignored)
   * @return the stored id
   */
  long save(UUID userId, StrategyHealth check);

  /**
   * The newest check of every adoption still in use.
   *
   * @param userId owner
   * @return checks, by instrument and style
   */
  List<StrategyHealth> latestOfActive(UUID userId);

  /**
   * The newest checks that did something (replaced, retired or suggested).
   *
   * @param userId owner
   * @param limit maximum rows
   * @return checks, newest first
   */
  List<StrategyHealth> recentActions(UUID userId, int limit);
}
