package ai.tradepilot.context.news;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * News feeds, under {@code tradepilot.context.news} (ADR-0028).
 *
 * @param enabled read feeds at all; off means decisions see no headlines
 * @param feeds public RSS or Atom feeds, read in this order
 * @param keywords per instrument, the words a headline must contain (whole words, any case)
 * @param maxHeadlines most headlines given to the AI and shown per instrument
 * @param maxAge older headlines are dropped
 * @param refreshEvery how often every feed is read again
 * @param eventHorizon high-impact calendar events this far ahead are told to the AI
 */
@ConfigurationProperties("tradepilot.context.news")
public record NewsSettings(
    @DefaultValue("true") boolean enabled,
    List<Feed> feeds,
    Map<String, List<String>> keywords,
    @DefaultValue("8") int maxHeadlines,
    @DefaultValue("12h") Duration maxAge,
    @DefaultValue("10m") Duration refreshEvery,
    @DefaultValue("6h") Duration eventHorizon) {

  /** Fills empty collections so callers never see {@code null}. */
  public NewsSettings {
    feeds = feeds == null ? List.of() : List.copyOf(feeds);
    keywords = keywords == null ? Map.of() : Map.copyOf(keywords);
    if (maxHeadlines < 1 || maxHeadlines > 20) {
      throw new IllegalArgumentException("maxHeadlines must be 1-20");
    }
  }

  /**
   * One feed.
   *
   * @param name publisher name shown with each headline
   * @param url feed address
   */
  public record Feed(String name, String url) {}
}
