package ai.tradepilot.execution.autopilot;

import ai.tradepilot.common.exchange.ExchangeVenue;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Storage of each account's trading mode (table {@code trading_account}). */
public interface TradingAccountRepository {

  /**
   * The account's mode.
   *
   * @param userId account owner
   * @return the stored mode, or {@link TradingMode#PAPER} when none is stored
   */
  TradingMode modeOf(UUID userId);

  /**
   * The account that sends orders with the exchange key, if any.
   *
   * @return the account, or empty when every account is on paper
   */
  Optional<UUID> exchangeAccount();

  /**
   * Stores a mode.
   *
   * @param userId account owner
   * @param mode new mode
   * @param at when it changed
   * @throws org.springframework.dao.DataIntegrityViolationException when another account already
   *     uses the exchange key
   */
  void setMode(UUID userId, TradingMode mode, Instant at);

  /**
   * Waits for, then holds until the current transaction ends, the lock that a change of the saved
   * exchange key also takes (IR-12). Without a database there is nothing to race, so the default
   * does nothing.
   */
  default void lockCredentials() {}

  /**
   * Which Delta account this account trades on (ADR-0109).
   *
   * @param userId account owner
   * @return the stored choice, or the testnet when none is stored
   */
  default ExchangeVenue venueOf(UUID userId) {
    return ExchangeVenue.TESTNET;
  }

  /**
   * Stores which Delta account this account trades on; creates the row on paper if there is none.
   *
   * @param userId account owner
   * @param venue the testnet or the real account
   * @param at when it changed
   */
  default void setVenue(UUID userId, ExchangeVenue venue, Instant at) {
    throw new UnsupportedOperationException("Switching Delta accounts needs the database");
  }
}
