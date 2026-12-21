package ai.tradepilot.execution.autopilot;

import java.math.BigDecimal;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Autopilot execution settings, bound from {@code tradepilot.trading.*} (ADR-0024).
 *
 * @param liveEnabled allow the real Delta account at all on this server (ADR-0109). On by default:
 *     choosing the real account is a deliberate switch in the app, behind the trader's password.
 *     Set {@code TRADEPILOT_TRADING_LIVE_ENABLED=false} to keep a server on the testnet whatever is
 *     chosen; with it off, orders only ever reach a test exchange
 * @param settlementAsset wallet asset trades are sized from ({@code USD} on Delta India)
 * @param confirmAfter a trade still being placed after this long is looked up on the exchange
 * @param giveUpAfter a trade the exchange still does not know after this long was never placed
 * @param equityCacheFor how long a wallet balance read is reused
 * @param requireExchangeStop pause new trades when an open trade has no stop-loss order on the
 *     exchange
 * @param alignToExchangePrice move a plan made on real-market candles to the exchange's live price
 *     before sending it, keeping its distances in points (ADR-0034)
 * @param maxPriceGapPct skip the trade when the exchange's price is further than this from the
 *     analysed close, in percent (the testnet price is then not following the real market)
 * @param balanceFallbackFor when Delta does not answer the balance read just before an order, a
 *     balance read this recently is used instead of skipping the trade (ADR-0053)
 * @param marginUse share of the balance that may back open positions as margin; the rest is a
 *     cushion for fees and price moves, so Delta does not refuse with insufficient_margin
 *     (ADR-0053)
 * @param entryLockWait how long a new entry waits for the account's previous entry (its check and
 *     order) to finish before it is skipped (ADR-0075)
 */
@ConfigurationProperties("tradepilot.trading")
public record TradingProperties(
    @DefaultValue("true") boolean liveEnabled,
    @DefaultValue("USD") String settlementAsset,
    @DefaultValue("30s") Duration confirmAfter,
    @DefaultValue("2m") Duration giveUpAfter,
    @DefaultValue("30s") Duration equityCacheFor,
    @DefaultValue("true") boolean requireExchangeStop,
    @DefaultValue("true") boolean alignToExchangePrice,
    @DefaultValue("0.5") BigDecimal maxPriceGapPct,
    @DefaultValue("15m") Duration balanceFallbackFor,
    @DefaultValue("0.9") BigDecimal marginUse,
    @DefaultValue("30s") Duration entryLockWait) {

  /** Returns the defaults with real money off, for tests. */
  public static TradingProperties defaults() {
    return new TradingProperties(
        false,
        "USD",
        Duration.ofSeconds(30),
        Duration.ofMinutes(2),
        Duration.ofSeconds(30),
        true,
        true,
        new BigDecimal("0.5"),
        Duration.ofMinutes(15),
        new BigDecimal("0.9"),
        Duration.ofSeconds(30));
  }
}
