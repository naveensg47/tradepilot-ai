package ai.tradepilot.journal.execution;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Read-only access to the orders the execution report measures. */
public interface ExecutionSource {

  /**
   * The account's trades created since a moment, oldest first.
   *
   * @param userId account
   * @param since earliest creation time; {@code null} for all time
   * @return trades
   */
  List<ExecutionTrade> trades(UUID userId, Instant since);
}
