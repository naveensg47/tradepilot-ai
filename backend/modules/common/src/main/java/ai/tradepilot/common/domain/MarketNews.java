package ai.tradepilot.common.domain;

import java.util.List;

/**
 * News and sentiment around one instrument at a candle close (Phase 3b, ADR-0028): recent headlines
 * that mention it and, for crypto, the market-wide Fear and Greed Index. Either part can be empty;
 * missing news is not a reason to trade or not to trade.
 *
 * @param headlines newest first
 * @param fearGreed the index, {@code null} when it does not apply or is unavailable
 */
public record MarketNews(List<NewsHeadline> headlines, FearGreed fearGreed) {

  /** Copies the list. */
  public MarketNews {
    headlines = headlines == null ? List.of() : List.copyOf(headlines);
  }

  /**
   * Is there anything to tell?
   *
   * @return {@code true} without headlines and without an index
   */
  public boolean isEmpty() {
    return headlines.isEmpty() && fearGreed == null;
  }

  /** Nothing known. */
  public static MarketNews none() {
    return new MarketNews(List.of(), null);
  }
}
