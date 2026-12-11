package ai.tradepilot.context.inputs;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Unit tests of {@link MarketInputs}. */
class MarketInputsTest {

  @Test
  void joinsTheInputsAndLeavesAFailingOneOut() {
    MarketInput good = input("good", List.of("- dollar down"));
    MarketInput broken =
        new MarketInput() {
          @Override
          public String name() {
            return "broken";
          }

          @Override
          public List<String> lines(String symbol, Instant now) {
            throw new IllegalStateException("down");
          }
        };
    MarketInputs inputs =
        new MarketInputs(
            List.of(broken, good, input("alerts", List.of("- CPI in 10 min"))),
            Clock.fixed(Instant.parse("2026-12-11T13:20:00Z"), ZoneOffset.UTC));

    assertThat(inputs.describe("XAUTUSD")).isEqualTo("- dollar down\n- CPI in 10 min\n");
    assertThat(new MarketInputs(List.of(), Clock.systemUTC()).describe("XAUTUSD")).isEmpty();
  }

  private static MarketInput input(String name, List<String> lines) {
    return new MarketInput() {
      @Override
      public String name() {
        return name;
      }

      @Override
      public List<String> lines(String symbol, Instant now) {
        return lines;
      }
    };
  }
}
