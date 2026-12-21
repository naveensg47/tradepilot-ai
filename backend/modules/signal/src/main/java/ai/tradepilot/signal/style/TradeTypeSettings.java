package ai.tradepilot.signal.style;

import ai.tradepilot.common.domain.TradingStyle;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Which kinds of trade the AI may plan on its own reads (ADR-0114). With trade types on, the AI is
 * offered every allowed type with that type's own stop range, and picks one per trade; with them
 * off, every own-read trade follows the instrument's trading style, as before.
 *
 * @param enabled whether the AI picks the trade type itself
 * @param allowed the types it may pick (default all three)
 */
@ConfigurationProperties("tradepilot.signal.trade-types")
public record TradeTypeSettings(
    @DefaultValue("true") boolean enabled,
    @DefaultValue("SCALP,INTRADAY,SWING") List<TradingStyle> allowed) {

  /** Keeps the allowed types in style order with no repeats; empty means all three. */
  public TradeTypeSettings {
    Set<TradingStyle> set =
        allowed == null || allowed.isEmpty()
            ? EnumSet.allOf(TradingStyle.class)
            : EnumSet.copyOf(allowed);
    allowed = List.copyOf(set);
  }

  /**
   * All three types allowed: for tests and the defaults.
   *
   * @return the defaults
   */
  public static TradeTypeSettings defaults() {
    return new TradeTypeSettings(true, List.of());
  }

  /**
   * Trade types off: every trade follows the instrument's style.
   *
   * @return settings with trade types off
   */
  public static TradeTypeSettings off() {
    return new TradeTypeSettings(false, List.of());
  }
}
