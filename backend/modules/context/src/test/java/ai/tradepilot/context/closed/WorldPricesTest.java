package ai.tradepilot.context.closed;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.context.http.ContextHttp;
import ai.tradepilot.context.http.FeedException;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** Tests reading the hourly prices and keeping them. */
class WorldPricesTest {

  /** 03:30 UTC, so the hour that started at 03:00 still runs. */
  private static final Instant NOW = Instant.ofEpochSecond(1_799_033_400);

  private static final long HOUR = NOW.getEpochSecond() - 1800;

  private final ContextHttp http = mock(ContextHttp.class);

  @Test
  void measuresFromTheLastHourThatEndedBeforeTheClose() {
    when(http.getAs("https://x.test/ES%3DF", "Mozilla/5.0")).thenReturn(answer());

    WorldPrices.Move move =
        prices(true).since(WorldMarket.US_SHARES, Instant.ofEpochSecond(HOUR - 3600)).orElseThrow();

    assertThat(move.percent()).isCloseTo(-2, within(1e-9));
    assertThat(move.at()).as("the running hour ends now, not in the future").isEqualTo(NOW);
  }

  @Test
  void oneAnswerServesEveryPageAndAFailureIsNotRepeatedAtOnce() {
    when(http.getAs(anyString(), anyString())).thenThrow(new FeedException("down"));
    WorldPrices prices = prices(true);

    assertThat(prices.since(WorldMarket.OIL, NOW)).isEmpty();
    assertThat(prices.since(WorldMarket.OIL, NOW)).isEmpty();
    verify(http, times(1)).getAs(anyString(), anyString());
  }

  @Test
  void switchedOffItReadsNothing() {
    assertThat(prices(false).since(WorldMarket.OIL, NOW)).isEmpty();
    verify(http, times(0)).getAs(anyString(), anyString());
  }

  /** Three hours: 100, a missing one, 98. */
  private static byte[] answer() {
    return """
    {"chart":{"result":[{"timestamp":[%d,%d,%d],
    "indicators":{"quote":[{"close":[100,null,98]}]}}]}}\
    """
        .formatted(HOUR - 7200, HOUR - 3600, HOUR)
        .getBytes(StandardCharsets.UTF_8);
  }

  private WorldPrices prices(boolean enabled) {
    return new WorldPrices(
        http,
        new WorldPriceSettings(enabled, "https://x.test/{symbol}", Duration.ofMinutes(5)),
        JsonMapper.builder().build(),
        Clock.fixed(NOW, ZoneOffset.UTC));
  }
}
