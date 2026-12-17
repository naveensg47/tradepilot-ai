package ai.tradepilot.user.keys;

import java.util.Optional;
import java.util.UUID;

/** Storage for {@link ExchangeKey} rows. */
public interface ExchangeKeyRepository {

  /**
   * Returns the key saved by one account.
   *
   * @param userId account id
   * @return the row, if any
   */
  Optional<ExchangeKey> find(UUID userId);

  /**
   * Returns only the designated owner’s saved key, independent of trading mode.
   *
   * @return the row, if any
   */
  Optional<ExchangeKey> findActive();

  /** Prevent rotating the shared credentials during exchange trading or known exposure. */
  void requireMutable(UUID userId);

  /**
   * Inserts or replaces the account's key.
   *
   * @param key the row to store
   */
  void save(ExchangeKey key);

  /**
   * Deletes the account's key.
   *
   * @param userId account id
   * @return whether a row was deleted
   */
  boolean delete(UUID userId);

  /**
   * Checks {@link #requireMutable} and saves the key as one step that a switch to exchange orders
   * cannot slip between (IR-12). The database version holds {@code ExchangeCredentialLock} for
   * both.
   *
   * @param key the row to store
   * @throws ExchangeKeyException when the key may not change now
   */
  default void saveIfMutable(ExchangeKey key) {
    requireMutable(key.userId());
    save(key);
  }

  /**
   * Checks {@link #requireMutable} and deletes the key as one step (IR-12).
   *
   * @param userId account id
   * @return whether a row was deleted
   * @throws ExchangeKeyException when the key may not change now
   */
  default boolean deleteIfMutable(UUID userId) {
    requireMutable(userId);
    return delete(userId);
  }
}
