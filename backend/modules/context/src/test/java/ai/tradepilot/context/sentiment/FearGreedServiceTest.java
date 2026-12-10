package ai.tradepilot.context.sentiment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.tradepilot.common.domain.FearGreed;
import ai.tradepilot.context.http.ContextHttp;
import ai.tradepilot.context.http.FeedException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** Unit tests for reading the Fear and Greed Index. */
class FearGreedServiceTest {

  private static final String ANSWER =
      """
      {"name":"Fear and Greed Index","data":[{"value":"25","value_classification":"Extreme Fear",
       "timestamp":"1765238400","time_until_update":"3600"}]}
      """;

  private final ContextHttp http = mock(ContextHttp.class);
  private final FearGreedService service =
      new FearGreedService(
          http,
          new FearGreedSettings(true, "https://fng.test/", List.of("BTCUSD")),
          JsonMapper.builder().build());

  @Test
  void parsesTheNewestValue() {
    FearGreed value = service.parse(ANSWER.getBytes(StandardCharsets.UTF_8));

    assertThat(value.value()).isEqualTo(25);
    assertThat(value.label()).isEqualTo("Extreme Fear");
    assertThat(value.asOf()).isEqualTo(Instant.ofEpochSecond(1765238400L));
  }

  @Test
  void rejectsAnAnswerWithoutData() {
    assertThatThrownBy(() -> service.parse("{\"data\":[]}".getBytes(StandardCharsets.UTF_8)))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void appliesOnlyToConfiguredInstrumentsAndKeepsTheLastValueOnFailure() {
    when(http.get(anyString(), anyMap())).thenReturn(ANSWER.getBytes(StandardCharsets.UTF_8));
    service.refresh();
    when(http.get(anyString(), anyMap())).thenThrow(new FeedException("fng.test unreachable"));
    service.refresh();

    assertThat(service.forSymbol("BTCUSD")).map(FearGreed::value).contains(25);
    assertThat(service.forSymbol("XAUTUSD")).isEmpty();
  }
}
