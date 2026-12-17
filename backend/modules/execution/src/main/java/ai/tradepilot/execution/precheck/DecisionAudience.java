package ai.tradepilot.execution.precheck;

import java.util.Optional;
import java.util.UUID;

/**
 * Port: which accounts a decision is for (IR-10). Most decisions are market reads that every
 * account may trade. A re-entry after a wick stop-out (ADR-0060) comes from one account's own
 * losing trade, so only that account is checked for it: another account never trades, or learns
 * about, someone else's stop-out.
 */
public interface DecisionAudience {

  /** Every decision is for every account (tests and callers without a database). */
  DecisionAudience EVERYONE = decisionId -> Optional.empty();

  /**
   * The one account a decision is for.
   *
   * @param decisionId the decision
   * @return the account when the decision is private to it; empty when every account may trade it
   */
  Optional<UUID> onlyFor(long decisionId);
}
