package ai.tradepilot.workshop;

import java.time.Instant;
import java.util.List;

/**
 * A strategy in the league with its trades since it joined.
 *
 * @param id database id
 * @param card the strategy; its rules never change after joining
 * @param joinedAt when it joined
 * @param leftAt when it left, or {@code null}
 * @param trades finished trades since then, oldest first
 */
public record LeagueMember(
    long id, StrategyCard card, Instant joinedAt, Instant leftAt, List<PlayedTrade> trades) {

  /**
   * Whether it still trades in the league.
   *
   * @return {@code false} after it left
   */
  public boolean active() {
    return leftAt == null;
  }
}
