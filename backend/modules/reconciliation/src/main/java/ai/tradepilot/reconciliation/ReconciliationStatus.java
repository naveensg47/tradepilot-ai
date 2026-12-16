package ai.tradepilot.reconciliation;

import ai.tradepilot.risk.discipline.ExchangeSyncStatus;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * The latest reconciliation result per account, as the discipline layer reads it. Kept in memory on
 * purpose: after a restart the first pass (at startup) rebuilds it from the exchange, which is the
 * source of truth.
 */
@Component
public class ReconciliationStatus implements ExchangeSyncStatus {

  private volatile UUID verifiedOwner;

  void invalidate() {
    verifiedOwner = null;
  }

  @Override
  public boolean readyForEntry(UUID userId) {
    return userId.equals(verifiedOwner) && problem(userId).isEmpty();
  }

  private final Map<UUID, String> problems = new ConcurrentHashMap<>();

  /** {@inheritDoc} */
  @Override
  public Optional<String> problem(UUID userId) {
    return Optional.ofNullable(problems.get(userId));
  }

  /**
   * Records the result of a pass for one account.
   *
   * @param userId account
   * @param problem the mismatch in plain words, or {@code null} when in sync
   * @return {@code true} when the result differs from the previous pass
   */
  boolean set(UUID userId, String problem) {
    verifiedOwner = problem == null ? userId : null;
    String before = problem == null ? problems.remove(userId) : problems.put(userId, problem);
    return problem == null ? before != null : !problem.equals(before);
  }

  /**
   * Clears every account except one (accounts that stopped trading on the exchange).
   *
   * @param keep the account to keep, may be {@code null}
   */
  void retainOnly(UUID keep) {
    problems.keySet().removeIf(u -> !u.equals(keep));
  }
}
