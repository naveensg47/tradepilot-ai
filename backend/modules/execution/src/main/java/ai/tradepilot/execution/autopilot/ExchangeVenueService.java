package ai.tradepilot.execution.autopilot;

import ai.tradepilot.common.exchange.ExchangeAuthException;
import ai.tradepilot.common.exchange.ExchangeException;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.common.exchange.ExchangeOwner;
import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.common.exchange.ExchangeVenueChangedEvent;
import ai.tradepilot.common.exchange.ExchangeVenueSource;
import ai.tradepilot.execution.trade.TradeRepository;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Switches the app between the Delta testnet and the trader's real Delta account (ADR-0109), and
 * tells the exchange adapter which one is in use.
 *
 * <p>The choice is the exchange owner's (ADR-0068), stored in {@code trading_account.venue}, and
 * kept in memory after the first read, so asking costs nothing on every Delta call. A switch:
 *
 * <ul>
 *   <li>waits until no autopilot trade is open or being placed, so every trade starts and ends on
 *       the same account, with the same key;
 *   <li>takes the same lock as a key change and a switch of trading mode (IR-12), so the three can
 *       never interleave;
 *   <li>to the real account, needs the server to allow real money ({@code
 *       tradepilot.trading.live-enabled}) and a real-account key that Delta accepts, checked by
 *       reading its balance first;
 *   <li>takes effect when it commits: the adapter, the price stream and the ledger all move
 *       together, and the switch is announced with {@link ExchangeVenueChangedEvent}.
 * </ul>
 *
 * <p>It does not change the trading mode. With "Real orders" on, the next trade after switching to
 * the real account is a real-money trade; the web layer asks for the password before that.
 */
@Service
public class ExchangeVenueService implements ExchangeVenueSource {

  private static final Logger log = LoggerFactory.getLogger(ExchangeVenueService.class);

  /**
   * What the app shows about the two accounts.
   *
   * @param venue the account in use
   * @param testnet whether the account in use is a test exchange (no real money)
   * @param testnetKey whether a testnet key is set up
   * @param liveKey whether a real-account key is set up
   * @param liveAllowed whether this server allows real money at all
   * @param openTrades autopilot trades still open or being placed; a switch waits for them
   * @param blocker why switching to the other account is not possible now; null when it is
   */
  public record Status(
      ExchangeVenue venue,
      boolean testnet,
      boolean testnetKey,
      boolean liveKey,
      boolean liveAllowed,
      int openTrades,
      String blocker) {}

  /**
   * Result of a switch.
   *
   * @param status the state after it
   * @param balance the new account's balance in the settlement asset, when it was read
   */
  public record Switched(Status status, BigDecimal balance) {}

  private final TradingAccountRepository repository;
  private final TradeRepository trades;
  private final ObjectProvider<ExchangeGateway> exchange;
  private final TradingProperties properties;
  private final ExchangeOwner owner;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  /** The account in use; null until first read. */
  private volatile ExchangeVenue current;

  /**
   * @param repository stored choice
   * @param trades open trades, which a switch waits for
   * @param exchange the adapter, to check keys and balances (looked up lazily: it asks this class
   *     which account to call)
   * @param properties whether real money is allowed on this server, and the settlement asset
   * @param owner the account whose choice counts (ADR-0068)
   * @param events announces a switch
   * @param clock time source
   */
  public ExchangeVenueService(
      TradingAccountRepository repository,
      TradeRepository trades,
      ObjectProvider<ExchangeGateway> exchange,
      TradingProperties properties,
      ExchangeOwner owner,
      ApplicationEventPublisher events,
      Clock clock) {
    this.repository = repository;
    this.trades = trades;
    this.exchange = exchange;
    this.properties = properties;
    this.owner = owner;
    this.events = events;
    this.clock = clock;
  }

  /**
   * {@inheritDoc}
   *
   * <p>The owner's stored choice; the testnet when there is no owner, nothing stored, or the
   * database cannot be read (then it is asked again next time).
   */
  @Override
  public ExchangeVenue current() {
    ExchangeVenue known = current;
    if (known != null) {
      return known;
    }
    Optional<UUID> id = owner.id();
    if (id.isEmpty()) {
      return ExchangeVenue.TESTNET;
    }
    try {
      ExchangeVenue loaded = repository.venueOf(id.get());
      current = loaded;
      log.info("Delta account in use: {}", loaded);
      return loaded;
    } catch (RuntimeException e) {
      log.warn(
          "Could not read which Delta account is chosen; using the testnet: {}", e.getMessage());
      return ExchangeVenue.TESTNET;
    }
  }

  /**
   * What the app shows about the two accounts, for one signed-in account.
   *
   * @param userId the signed-in account
   * @return the state
   */
  public Status status(UUID userId) {
    ExchangeVenue venue = current();
    ExchangeGateway gateway = exchange.getIfAvailable();
    int open = trades.findLive().size();
    ExchangeVenue other = venue == ExchangeVenue.LIVE ? ExchangeVenue.TESTNET : ExchangeVenue.LIVE;
    return new Status(
        venue,
        gateway == null || gateway.isTestnet(),
        gateway != null && gateway.tradingConfigured(ExchangeVenue.TESTNET),
        gateway != null && gateway.tradingConfigured(ExchangeVenue.LIVE),
        properties.liveEnabled(),
        open,
        blocker(userId, other, gateway, open).orElse(null));
  }

  /**
   * Switches to the other Delta account, at once.
   *
   * @param userId the signed-in account; must be the exchange owner
   * @param target the account to trade on from now on
   * @return the new state, and the new account's balance when it was read
   * @throws IllegalStateException when the switch is not possible now (the reason, in plain words,
   *     is the message)
   */
  @Transactional
  public Switched switchTo(UUID userId, ExchangeVenue target) {
    repository.lockCredentials();
    ExchangeVenue before = repository.venueOf(userId);
    if (before == target && owner.is(userId)) {
      current = target;
      return new Switched(status(userId), null);
    }
    ExchangeGateway gateway = exchange.getIfAvailable();
    int open = trades.findLive().size();
    Optional<String> blocked = blocker(userId, target, gateway, open);
    if (blocked.isPresent()) {
      log.info("User {} cannot switch to the {} Delta account: {}", userId, target, blocked.get());
      throw new IllegalStateException(blocked.get());
    }
    BigDecimal balance = checkKey(gateway, target);
    Instant now = clock.instant();
    repository.setVenue(userId, target, now);
    afterCommit(() -> {
      current = target;
      events.publishEvent(new ExchangeVenueChangedEvent(before, target, now));
    });
    log.warn(
        "User {} switched the Delta account {} -> {}{}",
        userId,
        before,
        target,
        target == ExchangeVenue.LIVE ? " (REAL MONEY)" : "");
    return new Switched(
        new Status(
            target,
            target == ExchangeVenue.TESTNET,
            gateway.tradingConfigured(ExchangeVenue.TESTNET),
            gateway.tradingConfigured(ExchangeVenue.LIVE),
            properties.liveEnabled(),
            0,
            null),
        balance);
  }

  /** Why a switch to {@code target} is not possible now, in plain words. */
  private Optional<String> blocker(
      UUID userId, ExchangeVenue target, ExchangeGateway gateway, int open) {
    if (!owner.is(userId)) {
      return Optional.of("Only the designated exchange owner can choose the Delta account.");
    }
    if (gateway == null) {
      return Optional.of("The exchange connection is not running.");
    }
    if (open > 0) {
      return Optional.of(
          "%d autopilot trade%s still open. Switch when %s finished, or close %s from Trades."
              .formatted(
                  open,
                  open == 1 ? " is" : "s are",
                  open == 1 ? "it has" : "they have",
                  open == 1 ? "it" : "them"));
    }
    if (target == ExchangeVenue.LIVE && !properties.liveEnabled()) {
      return Optional.of(
          "Real money is switched off on this server (TRADEPILOT_TRADING_LIVE_ENABLED=false).");
    }
    if (!gateway.tradingConfigured(target)) {
      return Optional.of(
          target == ExchangeVenue.LIVE
              ? "Add your real Delta API key first (Settings › Exchange › Real account)."
              : "Add your Delta testnet key first (Settings › Exchange › Testnet).");
    }
    return Optional.empty();
  }

  /**
   * Reads the new account's balance with its key, so a wrong or unwhitelisted key is found before
   * the switch, not on the first trade. A balance that cannot be read for another reason (Delta
   * down) does not block the switch.
   *
   * @return the balance, or null when Delta could not be asked
   */
  private BigDecimal checkKey(ExchangeGateway gateway, ExchangeVenue target) {
    try {
      BigDecimal balance = gateway.getBalance(target, properties.settlementAsset());
      log.info(
          "Delta {} account balance before switching: {} {}",
          target,
          balance.toPlainString(),
          properties.settlementAsset());
      return balance;
    } catch (ExchangeAuthException e) {
      throw new IllegalStateException(
          "Delta refused the "
              + (target == ExchangeVenue.LIVE ? "real-account" : "testnet")
              + " key. Check it has Trading permission and your IP is whitelisted on Delta.",
          e);
    } catch (ExchangeException e) {
      log.warn("Could not read the {} balance before switching: {}", target, e.getMessage());
      return null;
    }
  }

  /** Runs the action once the current transaction commits, or now when there is none. */
  private static void afterCommit(Runnable action) {
    if (TransactionSynchronizationManager.isSynchronizationActive()) {
      TransactionSynchronizationManager.registerSynchronization(
          new TransactionSynchronization() {
            @Override
            public void afterCommit() {
              action.run();
            }
          });
    } else {
      action.run();
    }
  }
}
