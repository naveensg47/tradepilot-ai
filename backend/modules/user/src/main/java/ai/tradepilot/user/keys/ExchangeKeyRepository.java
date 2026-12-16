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
}
