package ai.tradepilot.common.domain;

import java.util.List;

/**
 * News and sentiment around one instrument at a candle close (Phase 3b, ADR-0028): recent headlines
 * that mention it, for crypto the market-wide Fear and Greed Index, and high-impact events coming
 * up. Any part can be empty; missing news is not a reason to trade or not to trade.
 *
 * @param headlines newest first
 * @param fearGreed the index, {@code null} when it does not apply or is unavailable
 * @param upcomingEvents high-impact events in the next few hours, soonest first
 */
public record MarketNews(
    List<NewsHeadline> headlines, FearGreed fearGreed, List<UpcomingEvent> upcomingEvents) {

  /** Copies the lists. */
  public MarketNews {
    headlines = headlines == null ? List.of() : List.copyOf(headlines);
    upcomingEvents = upcomingEvents == null ? List.of() : List.copyOf(upcomingEvents);
  }

  /**
   * Is there anything to tell? (Not named {@code isEmpty}, so JSON mappers do not store it as a
   * property.)
   *
   * @return {@code true} with at least one headline, an index or an event
   */
  public boolean hasAny() {
    return !headlines.isEmpty() || fearGreed != null || !upcomingEvents.isEmpty();
  }

  /** Nothing known. */
  public static MarketNews none() {
    return new MarketNews(List.of(), null, List.of());
  }
}
