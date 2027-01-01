package ai.tradepilot.execution.precheck;

import ai.tradepilot.common.domain.TimeRange;
import ai.tradepilot.risk.quality.SetupGrade;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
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
  default List<PreTradeCheck> recent(UUID userId, int limit) {
    return recent(userId, TimeRange.ANY, limit);
  }

  /**
   * One account's newest checks made inside a range (ADR-0117).
   *
   * @param userId account
   * @param range when the check was made
   * @param limit maximum rows
   * @return checks, newest first
   */
  List<PreTradeCheck> recent(UUID userId, TimeRange range, int limit);

  /**
   * One account's checks of the given signals, so AI Insights can say why an idea was not traded.
   *
   * @param userId account
   * @param decisionIds decisions with a signal; may be empty
   * @return the checks by decision id; a signal that was never checked is absent
   */
  Map<Long, PreTradeCheck> byDecisions(UUID userId, Collection<Long> decisionIds);

  /**
   * Counts one account's checks since a moment, for the "Why no trades?" report: {@code ALLOWED}
   * for passed checks and each veto code for blocked ones (a check can carry several vetoes).
   *
   * @param userId account owner
   * @param since earliest check time
   * @return counts by {@code ALLOWED} or veto code
   */
  Map<String, Long> countResults(UUID userId, Instant since);

  /**
   * The setup grade a check sized its trade by (ADR-0064).
   *
   * @param checkId the check
   * @return the grade; empty when the check does not exist or was made before grades existed
   */
  default Optional<SetupGrade> gradeOf(long checkId) {
    return Optional.empty();
  }
}
