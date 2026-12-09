package ai.tradepilot.execution.autopilot;

import ai.tradepilot.common.exchange.ExchangeGateway;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * The exchange wallet balance that real trades are sized from, read at most once per cache period
 * (the discipline engine asks every 15 s for every account).
 */
@Component
public class WalletEquity {

  private static final Logger log = LoggerFactory.getLogger(WalletEquity.class);

  private final ExchangeGateway exchange;
  private final TradingProperties properties;
  private final Clock clock;
  private BigDecimal cached;
  private Instant cachedAt;

  /**
   * @param exchange the trading venue
   * @param properties settlement asset and cache period
   * @param clock time source
   */
  public WalletEquity(ExchangeGateway exchange, TradingProperties properties, Clock clock) {
    this.exchange = exchange;
    this.properties = properties;
    this.clock = clock;
  }

  /**
   * The balance now, freshly read.
   *
   * @return the wallet balance in the settlement asset
   * @throws RuntimeException when the exchange cannot be read
   */
  public synchronized BigDecimal fresh() {
    cached = exchange.getBalance(properties.settlementAsset());
    cachedAt = clock.instant();
    log.debug("Wallet balance {} {}", cached.toPlainString(), properties.settlementAsset());
    return cached;
  }

  /**
   * The balance, reusing a recent read.
   *
   * @return the wallet balance in the settlement asset
   * @throws RuntimeException when there is no recent read and the exchange cannot be read
   */
  public synchronized BigDecimal current() {
    if (cached != null && cachedAt.plus(properties.equityCacheFor()).isAfter(clock.instant())) {
      return cached;
    }
    return fresh();
  }

  /**
   * The last balance read, however old.
   *
   * @return the balance, or {@code null} when it was never read
   */
  public synchronized BigDecimal lastKnown() {
    return cached;
  }
}
