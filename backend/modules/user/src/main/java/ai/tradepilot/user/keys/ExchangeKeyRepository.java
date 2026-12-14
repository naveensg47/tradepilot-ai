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
   * Returns the key the exchange adapter should sign with (ADR-0057): the key of the account set to
   * trade on the exchange; when no account is, the most recently saved key. When the exchange
   * account has no saved key, nothing is returned, so another account's key is never used for its
   * orders and signing falls back to {@code .env}.
   *
   * @return the row, if any
   */
  Optional<ExchangeKey> findActive();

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
