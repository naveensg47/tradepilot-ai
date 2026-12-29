package ai.tradepilot.context.macro;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.tradepilot.context.http.ContextHttp;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** Unit tests of {@link MacroService} and {@link MacroQuote}. */
class MacroServiceTest {

  static final long LAST = 1_797_020_000L;

  private final ContextHttp http = mock(ContextHttp.class);
  private final MacroService service =
      new MacroService(
          http,
          new MacroSettings(true, "https://x/{symbol}", "", List.of("XAUTUSD"), 120, null),
          JsonMapper.builder().build());

  static String chart(double last, double prev, double hourAgo) {
    return """
    {"chart":{"result":[{"meta":{"regularMarketPrice":%s,"chartPreviousClose":%s,
     "regularMarketTime":%d},"timestamp":[%d,%d,%d],
     "indicators":{"quote":[{"close":[%s,null,%s]}]}}],"error":null}}
    """
        .formatted(last, prev, LAST, LAST - 5400, LAST - 3600, LAST, hourAgo, last);
  }

  @Test
  void describesTheDollarInPercentAndYieldsInBasisPoints() {
    MacroQuote dxy =
        service.parse(
            MacroSettings.DEFAULT_MARKETS.get(0),
            chart(99.12, 99.40, 99.17).getBytes(StandardCharsets.UTF_8));
    assertThat(dxy.line(Instant.ofEpochSecond(LAST)))
        .startsWith("- US dollar index 99.12: -0.28% today, -0.05% in the last hour (a falling");

    MacroQuote tnx =
        service.parse(
            MacroSettings.DEFAULT_MARKETS.get(2),
            chart(4.152, 4.182, 4.16).getBytes(StandardCharsets.UTF_8));
    assertThat(tnx.line(Instant.ofEpochSecond(LAST)))
        .startsWith("- US 10-year yield 4.152%: -3 bp today, -0.8 bp in the last");
  }

  @Test
  void showsTheEuroWithFourDecimalsAndSaysHowOldALatePriceIs() {
    MacroQuote euro =
        service.parse(
            MacroSettings.DEFAULT_MARKETS.get(1),
            chart(1.06774, 1.0700, 1.0665).getBytes(StandardCharsets.UTF_8));

    assertThat(euro.line(Instant.ofEpochSecond(LAST + 17)))
        .startsWith("- Euro in US dollars 1.0677: -0.21% today, +0.12% in the last hour (a");
    assertThat(euro.line(Instant.ofEpochSecond(LAST + 31 * 60)))
        .contains("in the last hour, price 31 min old (a rising euro");
  }

  @Test
  void keepsFreshQuotesForInstrumentsItAppliesTo() {
    when(http.get(contains("x/"), anyMap()))
        .thenReturn(chart(99.12, 99.40, 99.17).getBytes(StandardCharsets.UTF_8));
    service.refresh();

    Instant now = Instant.ofEpochSecond(LAST + 600);
    assertThat(service.lines("XAUTUSD", now)).hasSize(4);
    assertThat(service.lines("BTCUSD", now)).isEmpty();
    assertThat(service.lines("XAUTUSD", now.plusSeconds(3 * 3600))).as("stale").isEmpty();
  }

  @Test
  void refusesAnAnswerWithoutAPrice() {
    assertThatThrownBy(() ->
            service.parse(
                MacroSettings.DEFAULT_MARKETS.get(3),
                "{\"chart\":{\"result\":null}}".getBytes(StandardCharsets.UTF_8)))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
