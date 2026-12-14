package ai.tradepilot.common.exchange;

import java.util.Optional;

/**
 * Exchange API keys entered in Settings and stored encrypted (ADR-0057). A port: the exchange
 * adapter asks for the active key on every signed call, and the module that stores keys answers.
 * When nothing is stored, the adapter falls back to the key in {@code .env}.
 */
public interface StoredApiKeys {

  /**
   * The key the app trades with now.
   *
   * @return the decrypted key pair, or empty when none is stored
   */
  Optional<ApiKeyPair> active();
}
