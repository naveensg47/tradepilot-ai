package ai.tradepilot.execution.autopilot;

import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.common.exchange.ExchangeVenue;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * The exchange wallet balance that real trades are sized from, read at most once per cache period
 * (the discipline engine asks every 15 s for every account).
 *
 * <p>A balance belongs to the Delta account it was read from (ADR-0109): after a switch between the
 * testnet and the real account, an earlier read is never reused, so a real trade is never sized
 * from the testnet's balance.
 */
@Component
public class WalletEquity {

  private static final Logger log = LoggerFactory.getLogger(WalletEquity.class);

  /** Reads tried before an order is sized: the first one and two retries. */
  static final int SIZING_ATTEMPTS = 3;

  private final ExchangeGateway exchange;
  private final TradingProperties properties;
  private final Clock clock;
  private final Duration retryPause;
  private BigDecimal cached;
  private Instant cachedAt;
  private ExchangeVenue cachedVenue;

  /**
   * @param exchange the trading venue
   * @param properties settlement asset and cache period
   * @param clock time source
   */
  @Autowired
  public WalletEquity(ExchangeGateway exchange, TradingProperties properties, Clock clock) {
    this(exchange, properties, clock, Duration.ofMillis(500));
  }

  /**
   * @param exchange the trading venue
   * @param properties settlement asset, cache period and fallback window
   * @param clock time source
   * @param retryPause wait between balance reads before an order (zero in tests)
   */
  WalletEquity(
      ExchangeGateway exchange, TradingProperties properties, Clock clock, Duration retryPause) {
    this.exchange = exchange;
    this.properties = properties;
    this.clock = clock;
    this.retryPause = retryPause;
  }

  /**
   * The balance now, freshly read.
   *
   * @return the wallet balance in the settlement asset
   * @throws RuntimeException when the exchange cannot be read
   */
  public synchronized BigDecimal fresh() {
    ExchangeVenue venue = exchange.venue();
    BigDecimal read = exchange.getBalance(properties.settlementAsset());
    cached = read;
    cachedAt = clock.instant();
    cachedVenue = venue;
    log.debug("Wallet balance {} {}", cached.toPlainString(), properties.settlementAsset());
    return cached;
  }

  /**
   * The balance to size a new order from (ADR-0053). Reads it fresh, trying {@value
   * #SIZING_ATTEMPTS} times with a short pause, because one failed read used to skip the whole
   * trade. When every read fails, a balance read within {@code balanceFallbackFor} is used.
   *
   * @return the wallet balance in the settlement asset
   * @throws RuntimeException when no read works and there is no recent balance
   */
  public BigDecimal forSizing() {
    RuntimeException last = null;
    for (int attempt = 1; attempt <= SIZING_ATTEMPTS; attempt++) {
      try {
        return fresh();
      } catch (RuntimeException e) {
        last = e;
        log.warn(
            "Wallet balance read {} of {} failed: {}", attempt, SIZING_ATTEMPTS, e.getMessage());
        if (attempt < SIZING_ATTEMPTS && !pause(attempt)) {
          break;
        }
      }
    }
    synchronized (this) {
      if (sameVenue() && cachedAt.plus(properties.balanceFallbackFor()).isAfter(clock.instant())) {
        log.warn(
            "Using the balance read at {} ({} {}) to size the order",
            cachedAt,
            cached.toPlainString(),
            properties.settlementAsset());
        return cached;
      }
    }
    throw last;
  }

  /** Waits a little longer after each failed read; false when interrupted. */
  private boolean pause(int attempt) {
    if (retryPause.isZero()) {
      return true;
    }
    try {
      Thread.sleep(retryPause.multipliedBy(attempt));
      return true;
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return false;
    }
  }

  /**
   * The balance, reusing a recent read.
   *
   * @return the wallet balance in the settlement asset
   * @throws RuntimeException when there is no recent read and the exchange cannot be read
   */
  public synchronized BigDecimal current() {
    if (sameVenue() && cachedAt.plus(properties.equityCacheFor()).isAfter(clock.instant())) {
      return cached;
    }
    return fresh();
  }

  /**
   * The last balance read on the Delta account in use, however old.
   *
   * @return the balance, or {@code null} when it was never read there
   */
  public synchronized BigDecimal lastKnown() {
    return sameVenue() ? cached : null;
  }

  /** Whether a balance was read, and from the Delta account in use now. */
  private boolean sameVenue() {
    return cached != null && cachedVenue == exchange.venue();
  }
}
