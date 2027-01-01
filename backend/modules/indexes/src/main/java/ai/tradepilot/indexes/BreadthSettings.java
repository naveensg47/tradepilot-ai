package ai.tradepilot.indexes;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings under {@code tradepilot.index-breadth} (ADR-0199): which sector indexes and large shares
 * are shown beside Nifty and Sensex.
 *
 * @param urlTemplate price feed for many symbols at once; {@code {symbols}} is replaced by them
 * @param maxAge how long an answer is reused before the feed is asked again
 * @param sectors sector indexes
 * @param shares large shares of both indexes
 */
@ConfigurationProperties("tradepilot.index-breadth")
public record BreadthSettings(
    String urlTemplate, Duration maxAge, List<Member> sectors, List<Member> shares) {

  /**
   * One sector index or share.
   *
   * @param name name shown to the trader
   * @param feedSymbol symbol of the price feed
   */
  public record Member(String name, String feedSymbol) {

    /** Rejects an incomplete entry at startup. */
    public Member {
      if (name == null || feedSymbol == null) {
        throw new IllegalArgumentException(
            "A tradepilot.index-breadth entry needs name and feed-symbol");
      }
    }
  }

  /** Copies the lists and rejects missing settings. */
  public BreadthSettings {
    sectors = sectors == null ? List.of() : List.copyOf(sectors);
    shares = shares == null ? List.of() : List.copyOf(shares);
    if (urlTemplate == null || maxAge == null || maxAge.isNegative()) {
      throw new IllegalArgumentException(
          "tradepilot.index-breadth needs url-template and a max-age that is not negative");
    }
  }
}
