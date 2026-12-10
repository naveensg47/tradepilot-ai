package ai.tradepilot.signal.style;

import ai.tradepilot.common.domain.TradingStyle;
import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Trading style presets, bound from {@code tradepilot.signal.styles.*} (ADR-0029). A style missing
 * from the configuration uses the built-in preset of {@link #builtIn()}, so the file only needs the
 * values that differ.
 *
 * @param defaultStyle style of an instrument nobody has chosen one for
 * @param defaults per-instrument default styles that override {@code defaultStyle}
 * @param profiles the presets, by style
 */
@ConfigurationProperties("tradepilot.signal.styles")
public record TradingStyleSettings(
    @DefaultValue("SCALP") TradingStyle defaultStyle,
    Map<String, TradingStyle> defaults,
    Map<TradingStyle, StyleProfile> profiles) {

  /** Fills in the built-in presets for styles the configuration leaves out. */
  public TradingStyleSettings {
    Objects.requireNonNull(defaultStyle, "defaultStyle");
    defaults = defaults == null ? Map.of() : Map.copyOf(defaults);
    Map<TradingStyle, StyleProfile> merged = new EnumMap<>(builtIn());
    if (profiles != null) {
      merged.putAll(profiles);
    }
    profiles = Map.copyOf(merged);
  }

  /**
   * Returns the default style of one instrument.
   *
   * @param symbol instrument symbol
   * @return its own default, or the general one
   */
  public TradingStyle defaultOf(String symbol) {
    return defaults.getOrDefault(symbol, defaultStyle);
  }

  /**
   * Returns the preset of one style.
   *
   * @param style the style
   * @return its profile
   */
  public StyleProfile profile(TradingStyle style) {
    return profiles.get(style);
  }

  /**
   * The built-in presets (ADR-0029). Scalp aims for the trader's own point targets on 5-minute
   * candles; Intraday and Swing keep R-multiple targets on 15-minute and 1-hour candles.
   *
   * @return one profile per style
   */
  public static Map<TradingStyle, StyleProfile> builtIn() {
    Map<TradingStyle, StyleProfile> map = new EnumMap<>(TradingStyle.class);
    map.put(
        TradingStyle.SCALP,
        new StyleProfile(
            "5m",
            3,
            new BigDecimal("1.2"),
            new BigDecimal("0.2"),
            new BigDecimal("0.75"),
            new BigDecimal("2.5"),
            Map.of("BTCUSD", new BigDecimal("200"), "XAUTUSD", new BigDecimal("10"))));
    map.put(
        TradingStyle.INTRADAY,
        new StyleProfile(
            "15m",
            3,
            new BigDecimal("1.5"),
            new BigDecimal("0.25"),
            new BigDecimal("1.0"),
            new BigDecimal("2.5"),
            Map.of()));
    map.put(
        TradingStyle.SWING,
        new StyleProfile(
            "1h",
            3,
            new BigDecimal("1.5"),
            new BigDecimal("0.25"),
            new BigDecimal("1.0"),
            new BigDecimal("3.0"),
            Map.of()));
    return map;
  }

  /** Returns the built-in settings: every instrument on Scalp. For tests. */
  public static TradingStyleSettings defaultSettings() {
    return new TradingStyleSettings(TradingStyle.SCALP, Map.of(), null);
  }
}
