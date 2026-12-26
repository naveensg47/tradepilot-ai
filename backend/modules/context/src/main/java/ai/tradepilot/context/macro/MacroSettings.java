package ai.tradepilot.context.macro;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Live macro drivers, under {@code tradepilot.context.macro} (ADR-0047).
 *
 * @param enabled read them at all
 * @param urlTemplate chart URL; {@code {symbol}} is replaced by the market's ticker
 * @param historyUrlTemplate the same for past hourly prices; {@code {from}} and {@code {to}} are
 *     epoch seconds (ADR-0141)
 * @param appliesTo instruments whose reads get the lines
 * @param staleAfterMinutes a quote older than this is left out (markets shut)
 * @param markets the markets read
 */
@ConfigurationProperties("tradepilot.context.macro")
public record MacroSettings(
    @DefaultValue("true") boolean enabled,
    @DefaultValue(
            "https://query1.finance.yahoo.com/v8/finance/chart/{symbol}?interval=15m&range=2d")
        String urlTemplate,
    @DefaultValue(
            "https://query1.finance.yahoo.com/v8/finance/chart/{symbol}?interval=1h&period1={from}&period2={to}")
        String historyUrlTemplate,
    @DefaultValue({"XAUTUSD", "BTCUSD"}) List<String> appliesTo,
    @DefaultValue("120") int staleAfterMinutes,
    List<Market> markets) {

  /** Fills the default markets when none are configured. */
  public MacroSettings {
    appliesTo = appliesTo == null ? List.of() : List.copyOf(appliesTo);
    markets = markets == null || markets.isEmpty() ? DEFAULT_MARKETS : List.copyOf(markets);
  }

  /**
   * Dollar index, euro/dollar, US 10-year yield and WTI crude. Yahoo publishes the dollar index
   * about half an hour late but currencies live, so euro/dollar shows what the dollar does right
   * now (ADR-0131).
   */
  public static final List<Market> DEFAULT_MARKETS =
      List.of(
          new Market(
              "US dollar index",
              "DX-Y.NYB",
              false,
              "a falling dollar usually lifts gold, a rising one weighs on it",
              30),
          new Market(
              "Euro in US dollars",
              "EURUSD=X",
              false,
              "a rising euro means a falling dollar, which usually lifts gold in the same minute",
              0),
          new Market(
              "US 10-year yield",
              "^TNX",
              true,
              "falling yields usually lift gold, rising yields weigh on it",
              0),
          new Market(
              "WTI crude oil",
              "CL=F",
              false,
              "a crude jump on supply fears feeds inflation hedging into gold",
              0));

  /**
   * One market read.
   *
   * @param name plain name for the AI
   * @param symbol Yahoo ticker
   * @param yield {@code true} when the price is a yield in percent (changes shown in basis points)
   * @param note how it usually moves gold, for the AI
   * @param lateMinutes how late its live price comes, so past reads do not know it sooner
   */
  public record Market(String name, String symbol, boolean yield, String note, int lateMinutes) {}
}
