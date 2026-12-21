package ai.tradepilot.common.exchange;

/**
 * Answers "which Delta account are we on right now?" (ADR-0109). A port: the exchange adapter asks
 * on every call, so a switch in the app takes effect without a restart; the execution module, which
 * stores the choice, answers. Without an implementation the adapter stays on the testnet.
 */
public interface ExchangeVenueSource {

  /**
   * The account in use now.
   *
   * @return the venue; never null
   */
  ExchangeVenue current();
}
