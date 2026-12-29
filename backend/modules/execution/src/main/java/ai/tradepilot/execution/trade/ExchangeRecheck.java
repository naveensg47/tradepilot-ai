package ai.tradepilot.execution.trade;

/**
 * Port: compares the live trades with the exchange now, instead of waiting for the next scheduled
 * pass (ADR-0173). Reconciliation implements it; this module cannot depend on that one.
 */
@FunctionalInterface
public interface ExchangeRecheck {

  /** Runs one full pass: records fills and closes, and whether the account matches. */
  void reconcile();
}
