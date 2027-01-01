package ai.tradepilot.indexes;

import java.time.DayOfWeek;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings under {@code tradepilot.index-options} (ADR-0198): live candles and the paper trades in
 * weekly options.
 *
 * @param enabled whether paper trades are opened
 * @param urlTemplate candle feed; {@code {symbol}}, {@code {interval}} and {@code {range}} are
 *     replaced
 * @param vixSymbol the feed's symbol of India VIX
 * @param vixShare volatility used for a weekly option as a share of India VIX; 0.85 is what real
 *     Nifty prices of 2017 to 2020 showed
 * @param contracts the weekly options of each index
 */
@ConfigurationProperties("tradepilot.index-options")
public record IndexOptionSettings(
    boolean enabled,
    String urlTemplate,
    String vixSymbol,
    double vixShare,
    List<Contract> contracts) {

  /**
   * The weekly options of one index.
   *
   * @param market key of the index, as in {@code tradepilot.indexes.markets}
   * @param expiryDay weekday on which they expire; the trading day before it when that is a holiday
   * @param strikeStep points between two strikes
   */
  public record Contract(String market, DayOfWeek expiryDay, int strikeStep) {

    /** Rejects an incomplete contract at startup. */
    public Contract {
      if (market == null || expiryDay == null || strikeStep < 1) {
        throw new IllegalArgumentException(
            "A tradepilot.index-options contract needs market, expiry-day and strike-step");
      }
    }
  }

  /** Copies the list and rejects impossible numbers. */
  public IndexOptionSettings {
    contracts = contracts == null ? List.of() : List.copyOf(contracts);
    if (vixShare <= 0 || urlTemplate == null || vixSymbol == null) {
      throw new IllegalArgumentException(
          "tradepilot.index-options needs url-template, vix-symbol and a positive vix-share");
    }
  }

  /** The weekly options of an index. */
  Contract contract(String market) {
    return contracts.stream()
        .filter(c -> c.market().equals(market))
        .findFirst()
        .orElseThrow(() -> new IllegalArgumentException("No option contract for " + market));
  }
}
