package ai.tradepilot.execution.autopilot;

import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.common.exchange.ExchangeOwner;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Switches an account between paper trading and real orders on the exchange (ADR-0024).
 *
 * <p>Both directions take effect at once. Switching to paper is always safe: no new orders are
 * sent, and trades already on the exchange keep their stops and are still followed. Switching to
 * the exchange needs the owner's key, a test exchange (unless live trading was switched on, which
 * waits for the Phase 5 go-live gate), and no other account already using the key. The discipline
 * layer applies the same way in both modes, and both ledgers count, so switching never resets a
 * daily counter.
 */
@Service
public class TradingAccountService {

  private static final Logger log = LoggerFactory.getLogger(TradingAccountService.class);

  private final TradingAccountRepository repository;
  private final ExchangeGateway exchange;
  private final TradingProperties properties;
  private final Clock clock;
  private final ExchangeOwner owner;

  /**
   * @param repository stored modes
   * @param exchange the trading venue (key and testnet checks)
   * @param properties live-trading switch
   * @param clock time source
   * @param owner the account allowed to act on the exchange key (ADR-0068)
   */
  public TradingAccountService(
      TradingAccountRepository repository,
      ExchangeGateway exchange,
      TradingProperties properties,
      Clock clock,
      ExchangeOwner owner) {
    this.owner = owner;
    this.repository = repository;
    this.exchange = exchange;
    this.properties = properties;
    this.clock = clock;
  }

  /**
   * The account's mode.
   *
   * @param userId account owner
   * @return its mode, paper by default
   */
  public TradingMode modeOf(UUID userId) {
    return owner.is(userId) ? repository.modeOf(userId) : TradingMode.PAPER;
  }

  /**
   * The account that sends real orders, if any.
   *
   * @return the account
   */
  public Optional<UUID> exchangeAccount() {
    return repository.exchangeAccount().filter(id -> owner.is(id));
  }

  /** Ownership persists when switching to paper. */
  public Optional<UUID> designatedOwner() {
    return owner.id();
  }

  /**
   * Why the account cannot send orders to the exchange right now, in plain words.
   *
   * @param userId account owner
   * @return the reason, or empty when the exchange mode is available
   */
  public Optional<String> exchangeBlocker(UUID userId) {
    if (!owner.is(userId)) {
      return Optional.of("Only the designated exchange owner may enable exchange trading.");
    }
    if (!exchange.tradingConfigured()) {
      return Optional.of(
          "No Delta API key is set up yet. See docs/setup/credentials.md, then restart the app.");
    }
    if (!exchange.isTestnet() && !properties.liveEnabled()) {
      return Optional.of(
          "The app points at real-money Delta. Real orders stay off until the go-live check.");
    }
    Optional<UUID> other = repository.exchangeAccount();
    if (other.isPresent() && !other.get().equals(userId)) {
      return Optional.of("Another account already trades with the exchange key.");
    }
    return Optional.empty();
  }

  /**
   * Changes the account's mode, at once.
   *
   * <p>A switch to exchange orders runs in one transaction that first takes the same lock as a
   * change of the saved key (IR-12), so the checks below and the write see a finished key change,
   * never half of one, and a key change that started before this switch is refused after it.
   *
   * @param userId account owner
   * @param mode the new mode
   * @return the mode now in force
   * @throws IllegalStateException when the exchange mode is not available (see {@link
   *     #exchangeBlocker})
   */
  @Transactional
  public TradingMode setMode(UUID userId, TradingMode mode) {
    if (mode == TradingMode.EXCHANGE) {
      repository.lockCredentials();
    }
    TradingMode before = repository.modeOf(userId);
    if (before == mode && mode == TradingMode.PAPER) {
      return mode;
    }
    if (mode == TradingMode.EXCHANGE) {
      Optional<String> blocker = exchangeBlocker(userId);
      if (blocker.isPresent()) {
        log.info("User {} cannot switch to exchange orders: {}", userId, blocker.get());
        throw new IllegalStateException(blocker.get());
      }
    }
    try {
      repository.setMode(userId, mode, clock.instant());
    } catch (DataIntegrityViolationException e) {
      throw new IllegalStateException("Another account already trades with the exchange key.", e);
    }
    log.warn(
        "User {} switched trading mode {} -> {} (exchange {}, testnet={})",
        userId,
        before,
        mode,
        exchange.exchangeId(),
        exchange.isTestnet());
    return mode;
  }
}
