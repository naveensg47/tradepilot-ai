package ai.tradepilot.signal.afternews;

import static ai.tradepilot.signal.afternews.AfterNewsFixture.RELEASE;
import static ai.tradepilot.signal.afternews.AfterNewsFixture.before;
import static ai.tradepilot.signal.afternews.AfterNewsFixture.m5;
import static ai.tradepilot.signal.afternews.AfterNewsFixture.spike;
import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The spike rule, the follow-through and the reversal, and that each fires only once. */
class NewsSpikeReaderTest {

  private final AfterNewsSettings settings = AfterNewsSettings.defaults();

  @Test
  void aSpikeMustBeClearlyBiggerThanTheUsualCandle() {
    assertThat(NewsSpikeReader.isSpike(spike(), before(), settings)).isTrue();
    Candle quiet = m5(0, "2651", "2653", "2650.5", "2652");
    assertThat(NewsSpikeReader.isSpike(quiet, before(), settings)).as("2.5 points").isFalse();
    Candle doji = m5(0, "2650", "2662", "2649", "2650");
    assertThat(NewsSpikeReader.isSpike(doji, before(), settings)).as("no direction").isFalse();
  }

  @Test
  void aStrongCloseBeyondTheSpikeIsTheFollowThrough() {
    List<Candle> after =
        List.of(m5(1, "2660", "2661", "2656", "2658"), m5(2, "2658", "2666", "2657", "2665"));

    AfterNewsSetup s =
        NewsSpikeReader.read("US CPI", RELEASE, spike(), after, settings).orElseThrow();

    assertThat(s.kind()).isEqualTo(AfterNewsKind.FOLLOW_THROUGH);
    assertThat(s.direction()).isEqualTo(Direction.LONG);
    assertThat(s.spikeUp()).isTrue();
    assertThat(s.entry()).isEqualByComparingTo("2665");
    // Stop under the settle's low (2656) by a tenth of the spike (1.3 points).
    assertThat(s.stop()).isEqualByComparingTo("2654.7");
    assertThat(s.target1()).isEqualByComparingTo("2675.3");
    // Two risks (2685.6) beat the measured move (2675).
    assertThat(s.target2()).isEqualByComparingTo("2685.6");
    assertThat(s.headline()).isEqualTo("Move carried on up");
  }

  @Test
  void theFollowThroughFiresOnlyOnTheFirstCandleThatMakesIt() {
    List<Candle> after =
        List.of(m5(1, "2660", "2668", "2660", "2667"), m5(2, "2667", "2675", "2667", "2674"));

    assertThat(NewsSpikeReader.read("US CPI", RELEASE, spike(), after, settings)).isEmpty();
    assertThat(NewsSpikeReader.read("US CPI", RELEASE, spike(), after.subList(0, 1), settings))
        .isPresent();
  }

  @Test
  void aStrongCloseBackBeyondTheSpikeStartIsTheReversal() {
    List<Candle> after = List.of(m5(1, "2660", "2660", "2645", "2646"));

    AfterNewsSetup s =
        NewsSpikeReader.read("US CPI", RELEASE, spike(), after, settings).orElseThrow();

    assertThat(s.kind()).isEqualTo(AfterNewsKind.REVERSAL);
    assertThat(s.direction()).isEqualTo(Direction.SHORT);
    assertThat(s.stop()).isEqualByComparingTo("2663.3");
    assertThat(s.target1()).isEqualByComparingTo("2628.7");
    assertThat(s.target2()).isEqualByComparingTo("2611.4");
    assertThat(s.headline()).isEqualTo("Jump fully reversed, selling");
  }

  @Test
  void aWeakOrInsideCandleIsNoSetup() {
    List<Candle> weak = List.of(m5(1, "2660", "2670", "2659", "2664"));
    List<Candle> inside = List.of(m5(1, "2660", "2661", "2655", "2656"));

    assertThat(NewsSpikeReader.read("US CPI", RELEASE, spike(), weak, settings)).isEmpty();
    assertThat(NewsSpikeReader.read("US CPI", RELEASE, spike(), inside, settings)).isEmpty();
    assertThat(NewsSpikeReader.read("US CPI", RELEASE, spike(), List.of(), settings)).isEmpty();
  }
}
