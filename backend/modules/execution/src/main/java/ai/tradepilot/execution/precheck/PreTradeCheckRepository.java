package ai.tradepilot.execution.precheck;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Storage of pre-trade checks. */
public interface PreTradeCheckRepository {

  /**
   * Stores a check; a second check of the same decision for the same account is ignored.
   *
   * @param check the check
   * @return the new check's id, or empty if it already existed
   */
  Optional<Long> save(PreTradeCheck check);

  /**
   * The newest checks of one account, with the signal's symbol, direction and score.
   *
   * @param userId account
   * @param limit maximum rows
   * @return checks, newest first
   */
  List<PreTradeCheck> recent(UUID userId, int limit);
}
