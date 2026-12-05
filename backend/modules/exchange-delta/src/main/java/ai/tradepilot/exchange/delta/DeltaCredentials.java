package ai.tradepilot.exchange.delta;

/**
 * API key pair for Delta Exchange. {@link #toString()} never reveals the secret.
 *
 * @param apiKey public API key
 * @param apiSecret secret used for HMAC signing
 */
public record DeltaCredentials(String apiKey, String apiSecret) {

  /** Returns {@code true} if both key and secret are present. */
  public boolean isConfigured() {
    return apiKey != null && !apiKey.isBlank() && apiSecret != null && !apiSecret.isBlank();
  }

  /** Returns the API key with all but the last four characters hidden. */
  public String maskedApiKey() {
    if (apiKey == null || apiKey.isBlank()) {
      return "<none>";
    }
    return apiKey.length() <= 4 ? "****" : "****" + apiKey.substring(apiKey.length() - 4);
  }

  /** Masks both values so the record can never leak secrets into logs. */
  @Override
  public String toString() {
    return "DeltaCredentials[apiKey=" + maskedApiKey() + ", apiSecret=****]";
  }
}
