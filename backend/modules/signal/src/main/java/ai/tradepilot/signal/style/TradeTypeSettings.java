package ai.tradepilot.signal.style;

import ai.tradepilot.common.domain.TradingStyle;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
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
 * @param allowedBySymbol markets with their own, shorter list (ADR-0193): Bitcoin takes no scalps,
 *     because their costs are too large a share of what each one risks
 */
@ConfigurationProperties("tradepilot.signal.trade-types")
public record TradeTypeSettings(
    @DefaultValue("true") boolean enabled,
    @DefaultValue("SCALP,INTRADAY,SWING") List<TradingStyle> allowed,
    Map<String, List<TradingStyle>> allowedBySymbol) {

  /** Keeps the types in style order with no repeats; empty means all three. */
  public TradeTypeSettings {
    allowed = ordered(allowed);
    Map<String, List<TradingStyle>> own = new HashMap<>();
    if (allowedBySymbol != null) {
      allowedBySymbol.forEach((symbol, types) -> own.put(symbol, ordered(types)));
    }
    allowedBySymbol = Map.copyOf(own);
  }

  /** The types in style order with no repeats; all three when none are given. */
  private static List<TradingStyle> ordered(List<TradingStyle> types) {
    Set<TradingStyle> set =
        types == null || types.isEmpty()
            ? EnumSet.allOf(TradingStyle.class)
            : EnumSet.copyOf(types);
    return List.copyOf(set);
  }

  /**
   * The types the AI may pick on one market.
   *
   * @param symbol instrument symbol
   * @return the market's own list, else the general one
   */
  public List<TradingStyle> allowedOn(String symbol) {
    return allowedBySymbol.getOrDefault(symbol, allowed);
  }

  /**
   * Why a market takes no trades of a type, whoever plans them (ADR-0193): the AI, a code setup or
   * an adopted strategy.
   *
   * @param symbol instrument symbol
   * @param style the trade type
   * @return the reason in plain words, or empty when the type is open or trade types are off
   */
  public Optional<String> closedReason(String symbol, TradingStyle style) {
    List<TradingStyle> own = allowedBySymbol.get(symbol);
    if (!enabled || own == null || own.contains(style)) {
      return Optional.empty();
    }
    return Optional.of(
        "%s trades are off for this market: fees and slippage take too much of what each one risks."
            .formatted(
                style.name().charAt(0) + style.name().substring(1).toLowerCase(Locale.ROOT)));
  }

  /**
   * The type to use where a trade follows the instrument's own style: that style, or the smallest
   * type still open when the market does not take it.
   *
   * @param symbol instrument symbol
   * @param style the instrument's style
   * @return the type to plan and check with
   */
  public TradingStyle inPlaceOf(String symbol, TradingStyle style) {
    return closedReason(symbol, style).isEmpty() ? style : allowedOn(symbol).getFirst();
  }

  /**
   * All three types allowed: for tests and the defaults.
   *
   * @return the defaults
   */
  public static TradeTypeSettings defaults() {
    return new TradeTypeSettings(true, List.of(), Map.of());
  }

  /**
   * Trade types off: every trade follows the instrument's style.
   *
   * @return settings with trade types off
   */
  public static TradeTypeSettings off() {
    return new TradeTypeSettings(false, List.of(), Map.of());
  }
}
