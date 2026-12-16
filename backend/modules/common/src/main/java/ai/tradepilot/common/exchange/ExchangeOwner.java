package ai.tradepilot.common.exchange;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * The one app account allowed to act on the shared exchange key (ADR-0068): place and manage
 * orders, see the wallet, change the saved key and flatten the account from the panic button.
 *
 * <p>Set with {@code tradepilot.trading.exchange-owner-id} ({@code
 * TRADEPILOT_TRADING_EXCHANGE_OWNER_ID}). When it is not set, no account may send new exchange
 * orders. A single value object, injected everywhere, so every execution path asks the same
 * question in the same way.
 */
public final class ExchangeOwner {

  private static final ExchangeOwner NONE = new ExchangeOwner(null);

  private final UUID id;

  private ExchangeOwner(UUID id) {
    this.id = id;
  }

  /**
   * @param id the owner's account id
   * @return an owner set to that account
   */
  public static ExchangeOwner of(UUID id) {
    return new ExchangeOwner(Objects.requireNonNull(id, "id"));
  }

  /**
   * @return no owner configured
   */
  public static ExchangeOwner none() {
    return NONE;
  }

  /**
   * Parses the configured value; blank means no owner.
   *
   * @param value the property value, may be blank
   * @return the owner
   * @throws IllegalArgumentException when the value is not a UUID
   */
  public static ExchangeOwner parse(String value) {
    if (value == null || value.isBlank()) {
      return NONE;
    }
    try {
      return of(UUID.fromString(value.trim()));
    } catch (IllegalArgumentException e) {
      throw new IllegalArgumentException(
          "tradepilot.trading.exchange-owner-id must be an account id (UUID), got: " + value, e);
    }
  }

  /**
   * @return the owner's account id, empty when none is configured
   */
  public Optional<UUID> id() {
    return Optional.ofNullable(id);
  }

  /**
   * @param userId an account id, may be null
   * @return {@code true} when an owner is configured and it is this account
   */
  public boolean is(UUID userId) {
    return id != null && id.equals(userId);
  }

  /**
   * @return {@code true} when an owner is configured
   */
  public boolean configured() {
    return id != null;
  }

  @Override
  public String toString() {
    return id == null ? "ExchangeOwner[none]" : "ExchangeOwner[" + id + "]";
  }
}
