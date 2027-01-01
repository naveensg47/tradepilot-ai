package ai.tradepilot.indexes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** Tests reading the feed's answer. */
class YahooIndexPricesTest {

  private final YahooIndexPrices feed =
      new YahooIndexPrices(null, Fixtures.settings(), JsonMapper.builder().build());

  @Test
  void leavesOutMissingDaysAndKeepsTheNewestEntryOfADay() {
    // 31 December and 1 January at 9:15 India time, then 1 January again at 15:30.
    String body =
        """
        {"chart":{"result":[{"timestamp":[1798688700,1798775100,1798797600],"indicators":{"quote":[{
        "open":[null,25300.123,25301],"high":[1,25350,25360],"low":[1,25200,25200],
        "close":[1,25250,25275.5]}]}}]}}
        """;
    assertThat(feed.parse(body.getBytes(StandardCharsets.UTF_8)))
        .containsExactly(
            Fixtures.bar(Fixtures.FRIDAY, "25301.00", "25360.00", "25200.00", "25275.50"));
  }

  @Test
  void anEmptyAnswerIsAnError() {
    assertThatThrownBy(() -> feed.parse("{}".getBytes(StandardCharsets.UTF_8)))
        .hasMessageContaining("no days");
  }
}
