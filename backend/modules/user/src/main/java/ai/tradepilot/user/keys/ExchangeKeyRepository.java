package ai.tradepilot.user.keys;

import ai.tradepilot.common.exchange.ExchangeVenue;
import java.util.Optional;
import java.util.UUID;

/**
 * Storage for {@link ExchangeKey} rows: one key per app account and Delta account, testnet or real
 * (ADR-0109).
 */
public interface ExchangeKeyRepository {

  /**
   * Returns the key one account saved for one Delta account.
   *
   * @param userId account id
   * @param venue the testnet or the real account
   * @return the row, if any
   */
  Optional<ExchangeKey> find(UUID userId, ExchangeVenue venue);

  /**
   * Returns only the designated owner’s saved key for one Delta account, independent of trading
   * mode.
   *
   * @param venue the testnet or the real account
   * @return the row, if any
   */
  Optional<ExchangeKey> findActive(ExchangeVenue venue);

  /**
   * Refuses to change a key while it is trading: when its Delta account is the one in use with real
   * orders on, or has an autopilot trade still open.
   *
   * @param userId account id
   * @param venue the Delta account whose key would change
   * @throws ExchangeKeyException when the key may not change now
   */
  void requireMutable(UUID userId, ExchangeVenue venue);

  /**
   * Inserts or replaces the account's key for the row's Delta account.
   *
   * @param key the row to store
   */
  void save(ExchangeKey key);

  /**
   * Deletes the account's key for one Delta account.
   *
   * @param userId account id
   * @param venue the testnet or the real account
   * @return whether a row was deleted
   */
  boolean delete(UUID userId, ExchangeVenue venue);

  /**
   * Checks {@link #requireMutable} and saves the key as one step that a switch to exchange orders
   * cannot slip between (IR-12). The database version holds {@code ExchangeCredentialLock} for
   * both.
   *
   * @param key the row to store
   * @throws ExchangeKeyException when the key may not change now
   */
  default void saveIfMutable(ExchangeKey key) {
    requireMutable(key.userId(), key.venue());
    save(key);
  }

  /**
   * Checks {@link #requireMutable} and deletes the key as one step (IR-12).
   *
   * @param userId account id
   * @param venue the testnet or the real account
   * @return whether a row was deleted
   * @throws ExchangeKeyException when the key may not change now
   */
  default boolean deleteIfMutable(UUID userId, ExchangeVenue venue) {
    requireMutable(userId, venue);
    return delete(userId, venue);
  }
}
