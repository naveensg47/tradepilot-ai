package ai.tradepilot.backtest.forward;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Forward evidence ledger settings, bound from {@code tradepilot.forward.*} (ADR-0102 amendment 1).
 *
 * <p>The instrument list used to be written into {@link ForwardCollector} and the report endpoint,
 * unlike every other feature, so a new market added in configuration would have been skipped
 * silently. Only instruments that {@link ForwardModel} has a cost profile for are collected; the
 * others are logged once and left out rather than scored with another market's fees.
 *
 * @param enabled whether the collector writes observations at all
 * @param symbols instruments the collector observes and the report endpoint accepts
 */
@ConfigurationProperties("tradepilot.forward")
public record ForwardSettings(
    @DefaultValue("true") boolean enabled,
    @DefaultValue({"XAUTUSD", "BTCUSD"}) List<String> symbols) {

  /** Copies the list so later changes to the bound one cannot leak in. */
  public ForwardSettings {
    symbols = symbols == null ? List.of() : List.copyOf(symbols);
  }

  /**
   * Whether the report endpoint should accept this instrument.
   *
   * @param symbol exchange symbol, for example "XAUTUSD"
   * @return true when it is configured and has a cost profile
   */
  public boolean accepts(String symbol) {
    return symbol != null && symbols.contains(symbol) && ForwardModel.supports(symbol);
  }
}
