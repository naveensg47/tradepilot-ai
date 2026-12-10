package ai.tradepilot.context.news;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ai.tradepilot.common.domain.NewsHeadline;
import ai.tradepilot.context.http.FeedException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Unit tests for the RSS and Atom reader. */
class FeedParserTest {

  @Test
  void readsRssItems() {
    String rss =
        """
        <?xml version="1.0"?>
        <rss version="2.0" xmlns:dc="http://purl.org/dc/elements/1.1/"><channel>
          <item><title>  Bitcoin   tops $100k </title><link>https://x.test/a</link>
            <pubDate>Tue, 08 Dec 2026 10:00:00 GMT</pubDate></item>
          <item><title>Dated with dc</title><dc:date>2026-12-08T11:00:00Z</dc:date></item>
          <item><title>No date is skipped</title></item>
        </channel></rss>
        """;

    List<NewsHeadline> headlines = FeedParser.parse(bytes(rss), "CoinDesk");

    assertThat(headlines).hasSize(2);
    assertThat(headlines.get(0).title()).isEqualTo("Bitcoin tops $100k");
    assertThat(headlines.get(0).url()).isEqualTo("https://x.test/a");
    assertThat(headlines.get(0).publishedAt()).isEqualTo(Instant.parse("2026-12-08T10:00:00Z"));
    assertThat(headlines.get(1).publishedAt()).isEqualTo(Instant.parse("2026-12-08T11:00:00Z"));
    assertThat(headlines).allMatch(h -> h.source().equals("CoinDesk"));
  }

  @Test
  void readsAtomEntries() {
    String atom =
        """
        <feed xmlns="http://www.w3.org/2005/Atom">
          <entry><title>Gold steadies</title>
            <link rel="alternate" href="https://g.test/1"/>
            <updated>2026-12-08T09:30:00+00:00</updated></entry>
        </feed>
        """;

    List<NewsHeadline> headlines = FeedParser.parse(bytes(atom), "Google News");

    assertThat(headlines)
        .singleElement()
        .satisfies(h -> {
          assertThat(h.title()).isEqualTo("Gold steadies");
          assertThat(h.url()).isEqualTo("https://g.test/1");
        });
  }

  @Test
  void refusesExternalEntities() {
    String evil =
        """
        <?xml version="1.0"?>
        <!DOCTYPE r [<!ENTITY x SYSTEM "file:///etc/passwd">]>
        <rss><channel><item><title>&x;</title>
          <pubDate>Tue, 08 Dec 2026 10:00:00 GMT</pubDate></item></channel></rss>
        """;

    assertThatThrownBy(() -> FeedParser.parse(bytes(evil), "Evil"))
        .isInstanceOf(FeedException.class);
  }

  private static byte[] bytes(String text) {
    return text.getBytes(StandardCharsets.UTF_8);
  }
}
