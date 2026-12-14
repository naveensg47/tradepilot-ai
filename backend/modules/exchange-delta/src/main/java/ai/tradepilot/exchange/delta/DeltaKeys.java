package ai.tradepilot.exchange.delta;

import ai.tradepilot.common.exchange.ApiKeyPair;
import ai.tradepilot.common.exchange.StoredApiKeys;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * Which Delta key signs requests (ADR-0057): the key saved in Settings (stored encrypted) wins; if
 * there is none, the key from {@code .env} ({@code DELTA_API_KEY}, {@code DELTA_API_SECRET}) is
 * used, as before. Read on every signed call, so a key saved in Settings works at once, without a
 * restart.
 */
@Component
public class DeltaKeys {

  /** Where the key in use came from. */
  public enum Source {
    /** Saved in Settings, stored encrypted. */
    SETTINGS,
    /** From {@code .env}. */
    ENV,
    /** No key: market data works, trading does not. */
    NONE
  }

  private final DeltaProperties properties;
  private final ObjectProvider<StoredApiKeys> stored;

  /**
   * @param properties adapter settings holding the {@code .env} key
   * @param stored keys saved in Settings, when that module is present
   */
  public DeltaKeys(DeltaProperties properties, ObjectProvider<StoredApiKeys> stored) {
    this.properties = properties;
    this.stored = stored;
  }

  /** Returns the key to sign with now; may be unconfigured. */
  public DeltaCredentials current() {
    return fromSettings()
        .map(k -> new DeltaCredentials(k.apiKey(), k.apiSecret()))
        .filter(DeltaCredentials::isConfigured)
        .orElseGet(properties::credentials);
  }

  /** Returns where {@link #current()} comes from. */
  public Source source() {
    if (fromSettings()
        .map(k -> new DeltaCredentials(k.apiKey(), k.apiSecret()))
        .filter(DeltaCredentials::isConfigured)
        .isPresent()) {
      return Source.SETTINGS;
    }
    return properties.credentials().isConfigured() ? Source.ENV : Source.NONE;
  }

  /** The stored key, if a store exists and holds one. */
  private Optional<ApiKeyPair> fromSettings() {
    StoredApiKeys store = stored.getIfAvailable();
    return store == null ? Optional.empty() : store.active();
  }
}
