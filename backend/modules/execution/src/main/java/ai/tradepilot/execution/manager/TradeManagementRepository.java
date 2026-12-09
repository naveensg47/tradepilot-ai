package ai.tradepilot.execution.manager;

import java.util.Optional;

/** Storage of the trade manager's state per open trade, and the signal data it starts from. */
public interface TradeManagementRepository {

  /**
   * The manager's state of one trade.
   *
   * @param tradeId the trade
   * @return the state, or empty before the manager first saw the trade open
   */
  Optional<TradeManagement> find(long tradeId);

  /**
   * Stores the state of a trade, inserting it the first time.
   *
   * @param management the state
   */
  void save(TradeManagement management);

  /**
   * Reads the parts of a decision's signal the manager starts from.
   *
   * @param decisionId the decision ({@code analysis_run} id)
   * @return candle size, target 1 and ATR; empty when the decision has no signal
   */
  Optional<PlanSeed> seed(long decisionId);
}
