package ai.tradepilot.execution.manager;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/** In-memory {@link TradeManagementRepository} for unit tests of the manager and reconciliation. */
public class InMemoryTradeManagementRepository implements TradeManagementRepository {

  /** Stored states by trade id; tests read and seed it directly. */
  public final Map<Long, TradeManagement> rows = new LinkedHashMap<>();

  /** Signal data by decision id; tests seed it directly. */
  public final Map<Long, PlanSeed> seeds = new HashMap<>();

  /** {@inheritDoc} */
  @Override
  public Optional<TradeManagement> find(long tradeId) {
    return Optional.ofNullable(rows.get(tradeId));
  }

  /** {@inheritDoc} */
  @Override
  public void save(TradeManagement management) {
    rows.put(management.tradeId(), management);
  }

  /** {@inheritDoc} */
  @Override
  public Optional<PlanSeed> seed(long decisionId) {
    return Optional.ofNullable(seeds.get(decisionId));
  }
}
