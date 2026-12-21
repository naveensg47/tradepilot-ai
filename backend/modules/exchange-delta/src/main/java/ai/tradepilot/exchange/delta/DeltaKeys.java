package ai.tradepilot.exchange.delta;

import ai.tradepilot.common.exchange.ApiKeyPair;
import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.common.exchange.StoredApiKeys;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * Which Delta key signs requests (ADR-0057, ADR-0109). Each account has its own key: the testnet a
 * demo key, the real account a live key. For each, the key saved in Settings (stored encrypted)
 * wins; if there is none, the key from {@code .env} is used ({@code DELTA_API_KEY} / {@code
 * DELTA_API_SECRET} for the testnet, {@code DELTA_LIVE_API_KEY} / {@code DELTA_LIVE_API_SECRET} for
 * the real account). Read on every signed call, so a key saved in Settings works at once.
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

  private final DeltaProperties testnet;
  private final DeltaLiveProperties live;
  private final ObjectProvider<StoredApiKeys> stored;
  private final DeltaVenue venue;

  /**
   * @param testnet testnet settings holding the testnet {@code .env} key
   * @param live real-account settings holding the real-account {@code .env} key
   * @param stored keys saved in Settings, when that module is present
   * @param venue which account is in use now
   */
  public DeltaKeys(
      DeltaProperties testnet,
      DeltaLiveProperties live,
      ObjectProvider<StoredApiKeys> stored,
      DeltaVenue venue) {
    this.testnet = testnet;
    this.live = live;
    this.stored = stored;
    this.venue = venue;
  }

  /** Returns the key to sign with now, on the account in use; may be unconfigured. */
  public DeltaCredentials current() {
    return forVenue(venue.current());
  }

  /**
   * Returns the key for one account; may be unconfigured.
   *
   * @param target the testnet or the real account
   * @return the key saved in Settings, else the one from {@code .env}
   */
  public DeltaCredentials forVenue(ExchangeVenue target) {
    return fromSettings(target).orElseGet(() -> fromEnv(target));
  }

  /** Returns where {@link #current()} comes from. */
  public Source source() {
    return source(venue.current());
  }

  /**
   * Returns where one account's key comes from.
   *
   * @param target the testnet or the real account
   * @return settings, {@code .env} or none
   */
  public Source source(ExchangeVenue target) {
    if (fromSettings(target).isPresent()) {
      return Source.SETTINGS;
    }
    return fromEnv(target).isConfigured() ? Source.ENV : Source.NONE;
  }

  /** The {@code .env} key of one account. */
  private DeltaCredentials fromEnv(ExchangeVenue target) {
    return target == ExchangeVenue.LIVE ? live.credentials() : testnet.credentials();
  }

  /** The stored key of one account, if a store exists and holds a complete one. */
  private Optional<DeltaCredentials> fromSettings(ExchangeVenue target) {
    StoredApiKeys store = stored.getIfAvailable();
    Optional<ApiKeyPair> pair = store == null ? Optional.empty() : store.active(target);
    return pair.map(k -> new DeltaCredentials(k.apiKey(), k.apiSecret()))
        .filter(DeltaCredentials::isConfigured);
  }
}
