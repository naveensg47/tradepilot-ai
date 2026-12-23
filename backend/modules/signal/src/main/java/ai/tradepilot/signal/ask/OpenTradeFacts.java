package ai.tradepilot.signal.ask;

import java.util.UUID;

/**
 * Port: the trader's open and waiting-for-entry trades on one instrument, as facts for the AI
 * (ADR-0125). The execution module implements it, because this module must not depend on the one
 * that sends orders.
 */
public interface OpenTradeFacts {

  /**
   * Describes the trades.
   *
   * @param userId the trader
   * @param symbol instrument
   * @return one line per trade, or an empty string without any
   */
  String describe(UUID userId, String symbol);
}
