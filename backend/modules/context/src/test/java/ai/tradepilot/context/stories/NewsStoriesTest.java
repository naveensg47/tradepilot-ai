package ai.tradepilot.context.stories;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.common.domain.NewsHeadline;
import ai.tradepilot.context.news.NewsService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Tests the search for big stories with headlines like those of 2 January 2027. */
class NewsStoriesTest {

  private static final Instant NOW = Instant.parse("2027-01-02T20:00:00Z");

  private final NewsService news = mock(NewsService.class);
  private final NewsStories stories =
      new NewsStories(
          news,
          new NewsStorySettings(
              Set.of("strikes", "strike", "attack", "tariffs"),
              Set.of("bitcoin", "below", "after", "rises", "falls"),
              3,
              Duration.ofHours(96),
              2),
          Clock.fixed(NOW, ZoneOffset.UTC));

  @BeforeEach
  void setUp() {
    when(news.since(any()))
        .thenReturn(
            List.of(
                headline("Oil rises after Iran strikes - Reuters", 1),
                headline("Iran strikes: Bitcoin falls below 47,000 - CoinDesk", 2),
                headline("How Nifty may react to attack on Iran and Hormuz - Mint", 3),
                headline("Tankers leave Hormuz as Iran vows to strike back - Bloomberg", 4),
                headline("Iran strikes day two - Reuters", 5),
                headline("New tariffs on copper - Reuters", 6),
                headline("Iran football team wins - ESPN", 7)));
  }

  @Test
  void namesTheStoryMostPublishersWriteAbout() {
    List<NewsStory> found = stories.since(NOW.minus(Duration.ofHours(30)), 3);

    assertThat(found).as("one publisher on tariffs is no big story").hasSize(1);
    NewsStory story = found.getFirst();
    assertThat(story.topic()).isEqualTo("iran");
    assertThat(story.publishers()).as("Reuters twice counts once, football not").isEqualTo(4);
    assertThat(story.headline().title())
        .as("the newest of those that also name Hormuz, without the publisher")
        .isEqualTo("How Nifty may react to attack on Iran and Hormuz");
    assertThat(story.headline().source()).isEqualTo("Mint");
    assertThat(story.firstAt()).isEqualTo(NOW.minus(Duration.ofHours(5)));
  }

  @Test
  void neverLooksFurtherBackThanTheAgeLimit() {
    stories.since(Instant.EPOCH, 3);

    verify(news).since(NOW.minus(Duration.ofHours(96)));
  }

  @Test
  void theAiGetsItAsAHeadlineThatSaysHowBigItIs() {
    assertThat(stories.forAi())
        .singleElement()
        .satisfies(h -> assertThat(h.source()).isEqualTo("big story, 4 publishers"));
  }

  @Test
  void aQuietDayHasNoStory() {
    when(news.since(any())).thenReturn(List.of());

    assertThat(stories.since(NOW, 3)).isEmpty();
  }

  /** A headline some hours old. */
  private static NewsHeadline headline(String title, int hoursAgo) {
    return new NewsHeadline(
        title, "Google News shocks", "https://x.test", NOW.minus(Duration.ofHours(hoursAgo)));
  }
}
