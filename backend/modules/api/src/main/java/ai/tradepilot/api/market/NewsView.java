package ai.tradepilot.api.market;

import ai.tradepilot.common.domain.FearGreed;
import ai.tradepilot.common.domain.MarketNews;
import ai.tradepilot.common.domain.NewsHeadline;
import ai.tradepilot.common.domain.UpcomingEvent;
import java.time.Instant;
import java.util.List;

/**
 * JSON shape of the news around one instrument (ADR-0028): what the AI is shown. The sources ask
 * for attribution next to their data, so the view carries it.
 *
 * @param symbol instrument symbol
 * @param headlines recent headlines that mention the instrument, newest first
 * @param fearGreed the crypto Fear and Greed Index, or {@code null} when it does not apply
 * @param upcomingEvents high-impact events in the next hours, soonest first
 */
public record NewsView(
    String symbol,
    List<HeadlineView> headlines,
    FearGreedView fearGreed,
    List<EventView> upcomingEvents) {

  /** Converts the domain value. */
  public static NewsView from(String symbol, MarketNews news) {
    return new NewsView(
        symbol,
        news.headlines().stream().map(HeadlineView::from).toList(),
        news.fearGreed() == null ? null : FearGreedView.from(news.fearGreed()),
        news.upcomingEvents().stream().map(EventView::from).toList());
  }

  /**
   * One headline.
   *
   * @param title the headline
   * @param source publisher
   * @param url link to the article, may be null
   * @param publishedAt publication time
   */
  public record HeadlineView(String title, String source, String url, Instant publishedAt) {
    static HeadlineView from(NewsHeadline h) {
      return new HeadlineView(h.title(), h.source(), h.url(), h.publishedAt());
    }
  }

  /**
   * The Fear and Greed Index.
   *
   * @param value 0 (extreme fear) to 100 (extreme greed)
   * @param label the provider's word for the value
   * @param asOf when the provider computed it
   * @param attribution credit the provider asks to show next to the value
   * @param attributionUrl link for the credit
   */
  public record FearGreedView(
      int value, String label, Instant asOf, String attribution, String attributionUrl) {
    static FearGreedView from(FearGreed f) {
      return new FearGreedView(
          f.value(), f.label(), f.asOf(), "Alternative.me", "https://alternative.me/crypto/");
    }
  }

  /**
   * One upcoming event.
   *
   * @param title short name
   * @param eventTime release time
   */
  public record EventView(String title, Instant eventTime) {
    static EventView from(UpcomingEvent e) {
      return new EventView(e.title(), e.eventTime());
    }
  }
}
