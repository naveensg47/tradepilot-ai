package ai.tradepilot.context.macro;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.context.http.ContextHttp;
import ai.tradepilot.context.http.FeedException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** Past macro prices are told as they were known then (ADR-0141). */
class MacroHistoryTest {

  /** Midnight in New York on Tuesday 4 August 2026. */
  private static final Instant MIDNIGHT = Instant.parse("2026-08-04T04:00:00Z");

  private static final List<MacroSettings.Market> MARKETS =
      List.of(
          new MacroSettings.Market("Dollar", "DX", false, "note", 30),
          new MacroSettings.Market("Yield", "TNX", true, "note", 0));

  private final ContextHttp http = mock(ContextHttp.class);
  private final MacroHistory history =
      new MacroHistory(
          http,
          new MacroSettings(true, "", "https://x/{symbol}?{from}-{to}", List.of(), 120, MARKETS),
          JsonMapper.builder().build());

  /** 24 hourly bars from two hours before midnight; the price is 100 plus the bar's number. */
  private static byte[] bars() {
    long start = MIDNIGHT.getEpochSecond() - 7200;
    String times =
        IntStream.range(0, 24)
            .mapToObj(i -> Long.toString(start + i * 3600L))
            .collect(Collectors.joining(","));
    String closes =
        IntStream.range(0, 24)
            .mapToObj(i -> i == 5 ? "null" : Integer.toString(100 + i))
            .collect(Collectors.joining(","));
    return """
    {"chart":{"result":[{"meta":{"exchangeTimezoneName":"America/New_York"},"timestamp":[%s],
     "indicators":{"quote":[{"close":[%s]}]}}],"error":null}}
    """
        .formatted(times, closes)
        .getBytes(StandardCharsets.UTF_8);
  }

  private PastMacro load() {
    when(http.get(anyString(), anyMap())).thenReturn(bars());
    return history.load(MIDNIGHT, MIDNIGHT.plusSeconds(86_400));
  }

  @Test
  void usesOnlyHoursThatHadEndedAndMeasuresTheDayFromTheLastClose() {
    // At 10 past 4 hours after midnight, bar 5 (ends then) has no price, so bar 4 is the newest.
    List<String> lines = load().lines(MIDNIGHT.plusSeconds(4 * 3600 + 600));

    // Yesterday's last hour is bar 1 at 101; an hour before bar 4 is bar 3.
    assertThat(lines.get(0))
        .startsWith("- Dollar 104: +2.97% today, +0.97% in the last hour, price 70 min old");
    assertThat(lines.get(1)).startsWith("- Yield 104%: +300 bp today, +100 bp in the last hour");
  }

  @Test
  void aLatePriceIsLateHereToo() {
    // Bar 7 ends 6 hours after midnight. The dollar index comes 30 minutes late.
    PastMacro past = load();
    Instant end = MIDNIGHT.plusSeconds(6 * 3600);

    assertThat(past.lines(end.plusSeconds(600)).get(0)).startsWith("- Dollar 106");
    assertThat(past.lines(end.plusSeconds(600)).get(1)).startsWith("- Yield 107");
    assertThat(past.lines(end.plusSeconds(1800)).get(0)).startsWith("- Dollar 107");
  }

  @Test
  void aClosedMarketAndTheTimeBeforeTheFirstPriceHaveNoLine() {
    PastMacro past = load();

    assertThat(past.lines(MIDNIGHT.plusSeconds(30 * 3600))).isEmpty();
    assertThat(past.lines(MIDNIGHT.minusSeconds(7200))).isEmpty();
  }

  @Test
  void asksForTheWholePeriodAndRefusesAnEmptyAnswer() {
    load();
    verify(http).get(contains("x/DX?" + (MIDNIGHT.getEpochSecond() - 7 * 86_400) + "-"), anyMap());

    when(http.get(anyString(), anyMap()))
        .thenReturn("{\"chart\":{\"result\":null}}".getBytes(StandardCharsets.UTF_8));
    assertThatThrownBy(() -> history.load(MIDNIGHT, MIDNIGHT.plusSeconds(1)))
        .isInstanceOf(FeedException.class);
  }
}
