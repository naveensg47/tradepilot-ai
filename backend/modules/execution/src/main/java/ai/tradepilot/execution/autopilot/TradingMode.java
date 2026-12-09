package ai.tradepilot.execution.autopilot;

/** What the autopilot does with a trade the discipline layer allowed. */
public enum TradingMode {
  /** Records it as a paper trade, followed on live prices (Phase 2b behaviour). Default. */
  PAPER,
  /** Sends a bracket order to the exchange with the owner's key (Phase 2c, testnet). */
  EXCHANGE
}
