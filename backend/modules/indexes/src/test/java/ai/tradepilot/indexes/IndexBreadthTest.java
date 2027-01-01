package ai.tradepilot.indexes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.context.http.ContextHttp;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** Tests the sector and share moves: reading, reuse and a feed that fails. */
class IndexBreadthTest {

  private static final Instant NOW = Instant.parse("2027-01-01T10:05:00Z");
  private static final byte[] ANSWER =
      """
      {"^NSEBANK":{"timestamp":[1798796700,1798797600],"fulldayPrice":62838.0,
        "fulldayChangePercent":-0.193,"previousClose":62653.4},
       "LT.NS":{"timestamp":[1798796700],"fulldayPrice":null,"fulldayChangePercent":null}}
      """
          .getBytes(StandardCharsets.UTF_8);

  private final ContextHttp http = mock(ContextHttp.class);

  /** The service at a time, with answers reused for a minute. */
  private IndexBreadth at(Clock clock) {
    return new IndexBreadth(
        http,
        new BreadthSettings(
            "https://feed.test/?symbols={symbols}",
            Duration.ofMinutes(1),
            List.of(new BreadthSettings.Member("Banks", "^NSEBANK")),
            List.of(new BreadthSettings.Member("Larsen & Toubro", "LT.NS"))),
        JsonMapper.builder().build(),
        clock);
  }

  @Test
  void usesTheFullDayChangeAndLeavesOutMembersWithoutAPrice() {
    when(http.getAs(eq("https://feed.test/?symbols=%5ENSEBANK,LT.NS"), anyString()))
        .thenReturn(ANSWER);
    IndexBreadth.Breadth breadth = at(Clock.fixed(NOW, ZoneOffset.UTC)).current();
    assertThat(breadth.shares()).isEmpty();
    assertThat(breadth.sectors())
        .singleElement()
        .satisfies(m -> {
          assertThat(m.name()).isEqualTo("Banks");
          assertThat(m.changePct()).isEqualByComparingTo("-0.19");
        });
    assertThat(breadth.at()).isEqualTo(Instant.ofEpochSecond(1798797600));
  }

  @Test
  void asksTheFeedOnceAMinuteAndKeepsTheLastAnswerWhenItFails() {
    Clock clock = mock(Clock.class);
    when(clock.instant()).thenReturn(NOW, NOW.plusSeconds(30), NOW.plusSeconds(61));
    when(http.getAs(anyString(), anyString()))
        .thenReturn(ANSWER)
        .thenThrow(new IllegalStateException("HTTP 429"));
    IndexBreadth service = at(clock);
    IndexBreadth.Breadth first = service.current();
    assertThat(service.current()).isSameAs(first);
    assertThat(service.current()).isSameAs(first);
    verify(http, times(2)).getAs(anyString(), anyString());
  }
}
