package ai.tradepilot.common.exchange;

import java.util.Optional;

/**
 * Exchange API keys entered in Settings and stored encrypted (ADR-0057). A port: the exchange
 * adapter asks for the active key on every signed call, and the module that stores keys answers.
 * When nothing is stored, the adapter falls back to the key in {@code .env}.
 *
 * <p>The testnet and the real account each have their own key (ADR-0109): a demo key does not work
 * on the real exchange, and the other way round.
 */
public interface StoredApiKeys {

  /**
   * The key the app trades with on one Delta account.
   *
   * @param venue the testnet or the real account
   * @return the decrypted key pair, or empty when none is stored for that account
   */
  Optional<ApiKeyPair> active(ExchangeVenue venue);
}
