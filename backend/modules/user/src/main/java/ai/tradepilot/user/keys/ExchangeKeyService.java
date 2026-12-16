package ai.tradepilot.user.keys;

import ai.tradepilot.common.exchange.ApiKeyPair;
import ai.tradepilot.common.exchange.ExchangeAuthException;
import ai.tradepilot.common.exchange.ExchangeException;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.common.exchange.StoredApiKeys;
import ai.tradepilot.user.auth.SecretCipher;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/**
 * Settings › Exchange: saves, checks and removes the trader's Delta API key (ADR-0057), and serves
 * the key to the exchange adapter through {@link StoredApiKeys}.
 *
 * <p>The key and secret are encrypted with {@link SecretCipher} before they reach the database and
 * are never logged or returned; Settings only ever sees the last four characters of the key.
 *
 * <p>Saving checks the key with Delta straight away by reading the wallet balance, a read-only
 * call. If Delta refuses it, the previous key (or none) is put back, so a typo cannot stop the
 * autopilot. If Delta cannot be reached, the key is kept and the trader is told it is unchecked.
 */
@Service
public class ExchangeKeyService implements StoredApiKeys {

  private static final Logger log = LoggerFactory.getLogger(ExchangeKeyService.class);

  /**
   * Delta keys and secrets are long tokens of letters and digits; anything else is a paste slip.
   */
  private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9_\\-]{8,200}");

  /** Wallet asset read to check the key; Delta India settles in USD. */
  private static final String CHECK_ASSET = "USD";

  /** Where the key the adapter signs with comes from. */
  public enum Source {
    /** Saved in Settings. */
    SETTINGS,
    /** From {@code .env}. */
    ENV,
    /** No key anywhere: prices work, trading does not. */
    NONE
  }

  /** What Delta said when the saved key was tried. */
  public enum Check {
    /** Delta accepted it. */
    ACCEPTED,
    /** Delta could not be reached, so it is saved but unchecked. */
    NOT_CHECKED
  }

  /**
   * What Settings shows.
   *
   * @param available whether keys can be saved (the server has an encryption key)
   * @param saved whether this account has a key saved
   * @param keyHint last four characters of the saved key, or null
   * @param savedAt when it was saved, or null
   * @param source where the key in use comes from
   */
  public record Status(
      boolean available, boolean saved, String keyHint, Instant savedAt, Source source) {}

  /**
   * Result of saving a key.
   *
   * @param status the new state
   * @param check whether Delta accepted it
   * @param message plain-language result for the trader
   */
  public record SaveResult(Status status, Check check, String message) {}

  private final ExchangeKeyRepository repository;
  private final SecretCipher cipher;
  private final ObjectProvider<ExchangeGateway> exchange;
  private final Clock clock;

  /**
   * The decrypted key in use and its owner.
   *
   * @param userId account that saved it
   * @param pair key and secret
   */
  private record ActiveKey(UUID userId, ApiKeyPair pair) {}

  /**
   * The loaded key and when it was read.
   *
   * @param key key in use, if any
   * @param loadedAt when it was read from the database
   */
  private record Cached(Optional<ActiveKey> key, Instant loadedAt) {}

  /** How long a loaded key is reused before the database is read again. */
  private static final Duration RELOAD_AFTER = Duration.ofMinutes(1);

  /** Key in use; null means not loaded yet. Reset on every save and remove. */
  private volatile Cached active;

  /**
   * @param repository stored keys
   * @param cipher AES-GCM encryption with the server's key
   * @param exchange exchange adapter, used to check a new key; absent in some tests
   * @param clock time source
   */
  public ExchangeKeyService(
      ExchangeKeyRepository repository,
      SecretCipher cipher,
      ObjectProvider<ExchangeGateway> exchange,
      Clock clock) {
    this.repository = repository;
    this.cipher = cipher;
    this.exchange = exchange;
    this.clock = clock;
  }

  /**
   * Returns what Settings shows for one account.
   *
   * @param userId account id
   * @return the state
   */
  public Status status(UUID userId) {
    Optional<ExchangeKey> mine = repository.find(userId);
    return new Status(
        cipher.available(),
        mine.isPresent(),
        mine.map(ExchangeKey::keyHint).orElse(null),
        mine.map(ExchangeKey::createdAt).orElse(null),
        source());
  }

  /**
   * Encrypts and saves the key, then checks it with Delta.
   *
   * @param userId account id
   * @param apiKey API key as pasted
   * @param apiSecret API secret as pasted
   * @return the new state and what Delta said
   * @throws ExchangeKeyException when it cannot be stored or Delta refuses it
   */
  public synchronized SaveResult save(UUID userId, String apiKey, String apiSecret) {
    if (!cipher.available()) {
      throw new ExchangeKeyException(
          ExchangeKeyException.Reason.UNAVAILABLE,
          "Saving keys is off: set TRADEPILOT_ENCRYPTION_KEY on the server first.");
    }
    repository.requireMutable(userId);
    String key = clean(apiKey, "API key");
    String secret = clean(apiSecret, "API secret");
    Optional<ExchangeKey> previous = repository.find(userId);
    ExchangeKey row =
        new ExchangeKey(
            userId,
            cipher.encrypt(key.getBytes(StandardCharsets.UTF_8)),
            cipher.encrypt(secret.getBytes(StandardCharsets.UTF_8)),
            key.substring(key.length() - 4),
            clock.instant());
    repository.save(row);
    active = null;
    log.info("Exchange key ****{} saved for user {}", row.keyHint(), userId);

    if (!inUseBy(userId)) {
      return new SaveResult(
          status(userId),
          Check.NOT_CHECKED,
          "Saved. Only the designated exchange owner’s saved keys can be used.");
    }
    Check check = tryKey(userId, previous);
    String message =
        check == Check.ACCEPTED
            ? "Delta accepted the key. The autopilot uses it from now on."
            : "Saved, but Delta could not be reached to check it. It is used from now on.";
    return new SaveResult(status(userId), check, message);
  }

  /**
   * Removes the account's saved key; signing falls back to {@code .env}, if set there.
   *
   * @param userId account id
   * @return the new state
   */
  public synchronized Status remove(UUID userId) {
    repository.requireMutable(userId);
    if (repository.delete(userId)) {
      log.info("Exchange key removed for user {}", userId);
    }
    active = null;
    return status(userId);
  }

  /**
   * {@inheritDoc}
   *
   * <p>The key of the account trading on the exchange (see {@link
   * ExchangeKeyRepository#findActive()}). Decrypted once and kept in memory until the next save or
   * remove, and for at most a minute, so switching which account trades on the exchange is picked
   * up without a restart.
   */
  @Override
  public Optional<ApiKeyPair> active() {
    return activeKey().map(ActiveKey::pair);
  }

  /** The key in use with its owner, loading it on first use. */
  private synchronized Optional<ActiveKey> activeKey() {
    Cached current = active;
    Instant now = clock.instant();
    if (current == null || current.loadedAt().plus(RELOAD_AFTER).isBefore(now)) {
      current = new Cached(load(), now);
      active = current;
    }
    return current.key();
  }

  /** Whether the key in use is the one this account saved. */
  private boolean inUseBy(UUID userId) {
    return activeKey().map(k -> k.userId().equals(userId)).orElse(false);
  }

  /** Where the key in use comes from, as the adapter sees it. */
  private Source source() {
    if (active().isPresent()) {
      return Source.SETTINGS;
    }
    ExchangeGateway gateway = exchange.getIfAvailable();
    return gateway != null && gateway.tradingConfigured() ? Source.ENV : Source.NONE;
  }

  /**
   * Reads the wallet with the new key. On refusal, puts the previous row back and throws.
   *
   * @return whether Delta accepted it or could not be asked
   */
  private Check tryKey(UUID userId, Optional<ExchangeKey> previous) {
    ExchangeGateway gateway = exchange.getIfAvailable();
    if (gateway == null) {
      return Check.NOT_CHECKED;
    }
    try {
      gateway.getBalance(CHECK_ASSET);
      log.info("Delta accepted the new exchange key for user {}", userId);
      return Check.ACCEPTED;
    } catch (ExchangeAuthException e) {
      previous.ifPresentOrElse(repository::save, () -> repository.delete(userId));
      active = null;
      log.warn("Delta refused the new exchange key for user {}; previous key restored", userId);
      throw new ExchangeKeyException(
          ExchangeKeyException.Reason.REFUSED,
          "Delta refused this key. Check you copied both parts, the key has trading permission,"
              + " it is for the same Delta site (testnet or live), and your server's IP is"
              + " whitelisted.");
    } catch (ExchangeException e) {
      log.warn("Could not check the new exchange key with Delta: {}", e.getMessage());
      return Check.NOT_CHECKED;
    }
  }

  /** Decrypts the newest saved key; empty when none, or when it cannot be decrypted. */
  private Optional<ActiveKey> load() {
    Optional<ExchangeKey> latest = repository.findActive();
    if (latest.isEmpty()) {
      return Optional.empty();
    }
    ExchangeKey row = latest.get();
    try {
      ApiKeyPair pair =
          new ApiKeyPair(
              new String(cipher.decrypt(row.apiKeyCipher()), StandardCharsets.UTF_8),
              new String(cipher.decrypt(row.apiSecretCipher()), StandardCharsets.UTF_8));
      log.debug("Using exchange key {} saved in Settings", pair.maskedApiKey());
      return Optional.of(new ActiveKey(row.userId(), pair));
    } catch (RuntimeException e) {
      log.error(
          "Saved exchange key ****{} cannot be decrypted (was TRADEPILOT_ENCRYPTION_KEY"
              + " changed?); signing disabled",
          row.keyHint());
      throw new ExchangeKeyException(
          ExchangeKeyException.Reason.UNAVAILABLE, "Saved owner credentials cannot be read.");
    }
  }

  /** Trims and checks one pasted value. */
  private static String clean(String value, String label) {
    String trimmed = value == null ? "" : value.strip();
    if (!TOKEN.matcher(trimmed).matches()) {
      throw new ExchangeKeyException(
          ExchangeKeyException.Reason.INVALID,
          "That " + label + " does not look right. Copy it again from Delta (letters and digits).");
    }
    return trimmed;
  }
}
