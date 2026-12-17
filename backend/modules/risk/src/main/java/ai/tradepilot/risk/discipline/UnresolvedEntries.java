package ai.tradepilot.risk.discipline;

import java.util.List;
import java.util.UUID;

/**
 * Port: entry orders the app sent that the exchange never confirmed (IR-13). An order whose answer
 * was lost (a timeout) may still reach the exchange after the kill switch looked, so the panic
 * summary names it instead of calling the account flat. The execution module implements it over its
 * trades; reconciliation settles them later.
 */
public interface UnresolvedEntries {

  /** None known, for tests and callers without a trade store. */
  UnresolvedEntries NONE = userId -> List.of();

  /**
   * The owner's entries still being placed or unconfirmed, in plain words, for example "BTCUSD buy
   * 5 contracts (tp-41)".
   *
   * @param userId the exchange owner
   * @return one line per unresolved entry, empty when there is none
   */
  List<String> describe(UUID userId);
}
