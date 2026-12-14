package ai.tradepilot.common.exchange;

/**
 * An exchange API key and its secret. {@link #toString()} never reveals the secret, so the pair can
 * be logged by accident without leaking it.
 *
 * @param apiKey public API key
 * @param apiSecret secret used to sign requests
 */
public record ApiKeyPair(String apiKey, String apiSecret) {

  /** Returns the API key with all but the last four characters hidden. */
  public String maskedApiKey() {
    if (apiKey == null || apiKey.isBlank()) {
      return "<none>";
    }
    return apiKey.length() <= 4 ? "****" : "****" + apiKey.substring(apiKey.length() - 4);
  }

  /** Masks both values. */
  @Override
  public String toString() {
    return "ApiKeyPair[apiKey=" + maskedApiKey() + ", apiSecret=****]";
  }
}
