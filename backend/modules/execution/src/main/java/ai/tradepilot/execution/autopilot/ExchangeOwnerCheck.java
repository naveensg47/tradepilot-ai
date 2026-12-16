package ai.tradepilot.execution.autopilot;

import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.common.exchange.ExchangeOwner;
import ai.tradepilot.execution.trade.ManagedTrade;
import ai.tradepilot.execution.trade.TradeRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.stereotype.Component;

/**
 * Refuses to start when the exchange owner setting (ADR-0068) does not match what is already on the
 * exchange.
 *
 * <p>Only the owner's trades are managed, reconciled and closed by the panic button. A missing or
 * wrong owner id would therefore leave real exchange exposure without trailing, exits,
 * reconciliation or a working panic button, silently. So start-up stops, with the fix in the
 * message, when an account other than the owner is in exchange mode or has a live trade. Runs while
 * the context is built (after Flyway, before any scheduler starts).
 */
@Component
public class ExchangeOwnerCheck implements InitializingBean {

  private static final Logger log = LoggerFactory.getLogger(ExchangeOwnerCheck.class);

  static final String HOW_TO_FIX =
      " Set TRADEPILOT_TRADING_EXCHANGE_OWNER_ID in backend/.env to your account id"
          + " (SELECT id, email FROM app_user;), see docs/setup/credentials.md section 9.";

  private final ExchangeOwner owner;
  private final TradingAccountRepository accounts;
  private final TradeRepository trades;
  private final ExchangeGateway exchange;

  /**
   * @param owner the configured owner, may be none
   * @param accounts stored trading modes
   * @param trades live trades
   * @param exchange the trading venue (is a key configured?)
   */
  public ExchangeOwnerCheck(
      ExchangeOwner owner,
      TradingAccountRepository accounts,
      TradeRepository trades,
      ExchangeGateway exchange) {
    this.owner = owner;
    this.accounts = accounts;
    this.trades = trades;
    this.exchange = exchange;
  }

  /** Runs the check once the bean is ready. */
  @Override
  public void afterPropertiesSet() {
    verify();
  }

  /**
   * Checks the owner against stored modes and live trades.
   *
   * @throws IllegalStateException when exchange exposure would be left without an owner
   */
  void verify() {
    Optional<UUID> inExchangeMode = accounts.exchangeAccount();
    List<UUID> foreignLive =
        trades.findLive().stream()
            .map(ManagedTrade::userId)
            .filter(u -> !owner.is(u))
            .distinct()
            .toList();
    if (inExchangeMode.isPresent() && !owner.is(inExchangeMode.get())) {
      throw new IllegalStateException(
          "Account "
              + inExchangeMode.get()
              + " is in exchange mode, but it is not the exchange owner ("
              + owner.id().map(UUID::toString).orElse("not set")
              + "). Its trades would not be managed or closed by the panic button."
              + HOW_TO_FIX);
    }
    if (!foreignLive.isEmpty()) {
      throw new IllegalStateException(
          "Live trades belong to "
              + foreignLive
              + ", not the exchange owner ("
              + owner.id().map(UUID::toString).orElse("not set")
              + "). They would not be managed or closed by the panic button."
              + HOW_TO_FIX);
    }
    if (owner.configured()) {
      log.info("Exchange owner is account {}", owner.id().orElseThrow());
    } else if (keyConfigured()) {
      log.warn(
          "An exchange key is set but no exchange owner is: no exchange orders will be sent and"
              + " the panic button cannot close anything on the exchange.{}",
          HOW_TO_FIX);
    }
  }

  /** Whether an exchange key is configured; an unreadable key counts as configured. */
  private boolean keyConfigured() {
    try {
      return exchange.tradingConfigured();
    } catch (RuntimeException e) {
      return true;
    }
  }
}
