package ai.tradepilot.indexes;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.List;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** Reads the feed's answer. */
class YahooIndexCandlesTest {

  @Test
  void joinsTheUnfinishedCandleAndDropsWhatIsNotTrading() {
    // 9:00 (before trading), 9:15, a hole at 9:20, 9:25, and the last trade at 9:27:10.
    String body =
        """
        {"chart":{"result":[{"timestamp":[1799033400,1799034300,1799034600,1799034900,1799035030],
        "indicators":{"quote":[{"open":[1,100,null,103,104],"high":[1,105,null,104,109],
        "low":[1,99,null,102,101],"close":[1,102,null,104,108]}]}}]}}
        """;
    YahooIndexCandles feed =
        new YahooIndexCandles(
            null, PaperFixtures.options(), JsonMapper.builder().build(), Clock.systemUTC());
    List<Candle> candles = feed.parse(body.getBytes(StandardCharsets.UTF_8), CandleInterval.M5);
    assertThat(candles).hasSize(2);
    assertThat(candles.getLast().start().getEpochSecond()).isEqualTo(1799034900);
    assertThat(candles.getLast().high()).isEqualTo(109);
    assertThat(candles.getLast().low()).isEqualTo(101);
    assertThat(candles.getLast().close()).isEqualTo(108);
  }
}
