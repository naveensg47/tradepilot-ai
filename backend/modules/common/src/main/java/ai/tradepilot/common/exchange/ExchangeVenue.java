package ai.tradepilot.common.exchange;

/**
 * Which Delta account the app trades on (ADR-0109): the testnet, where money is not real, or the
 * trader's real account. Chosen in the app and kept across restarts; analysis is the same on both,
 * because it always reads real-market candles (ADR-0034).
 */
public enum ExchangeVenue {
  /** Delta's test exchange (demo account). Default. */
  TESTNET,
  /** The trader's real Delta account: real money. */
  LIVE
}
