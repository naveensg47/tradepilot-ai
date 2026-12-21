package ai.tradepilot.execution.autopilot;

import java.math.BigDecimal;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Testnet trades judged on the real market (ADR-0113), bound from {@code
 * tradepilot.trading.real-market-exits.*}.
 *
 * @param enabled on the testnet, the trade manager closes a trade when the real market reaches its
 *     stop or final target, and the exchange's own stop and take-profit sit further out as a
 *     backstop; off means the testnet's prices decide, as before
 * @param backstopPct how much further out (percent of the price) the exchange's stop and
 *     take-profit sit; they only act when the app is down or the testnet runs far from the real
 *     market. The testnet drifted up to about 0.12% from the real market on 2026-12-21.
 */
@ConfigurationProperties("tradepilot.trading.real-market-exits")
public record RealMarketExitSettings(
    @DefaultValue("true") boolean enabled, @DefaultValue("0.15") BigDecimal backstopPct) {

  /** The defaults: on, 0.15%. */
  public static RealMarketExitSettings defaults() {
    return new RealMarketExitSettings(true, new BigDecimal("0.15"));
  }

  /** Off: testnet prices decide, as before ADR-0113. */
  public static RealMarketExitSettings off() {
    return new RealMarketExitSettings(false, BigDecimal.ZERO);
  }
}
