package ai.tradepilot.signal.openingbell;

import static ai.tradepilot.signal.openingbell.OpeningBellFixture.LONDON_OPEN;
import static ai.tradepilot.signal.openingbell.OpeningBellFixture.m5;
import static ai.tradepilot.signal.openingbell.OpeningBellFixture.range;
import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Opening range breakouts and fake-outs on 5 minute candles (ADR-0070). */
class OpeningRangeReaderTest {

  private static final OpeningBellSettings SETTINGS = OpeningBellSettings.defaults();

  private static Optional<OpeningBellSetup> read(Candle... window) {
    return OpeningRangeReader.read("London open", LONDON_OPEN, range(), List.of(window), SETTINGS);
  }

  @Test
  void aStrongCloseAboveTheRangeIsABreakoutWithAPlan() {
    OpeningBellSetup b = read(m5(3, "2659", "2664", "2658", "2663")).orElseThrow();

    assertThat(b.kind()).isEqualTo(OpeningBellKind.BREAKOUT);
    assertThat(b.direction()).isEqualTo(Direction.LONG);
    assertThat(b.rangeHigh()).isEqualByComparingTo("2660");
    assertThat(b.rangeLow()).isEqualByComparingTo("2650");
    assertThat(b.entry()).isEqualByComparingTo("2663");
    assertThat(b.stop()).isEqualByComparingTo("2655");
    assertThat(b.target1()).isEqualByComparingTo("2670");
    assertThat(b.target2()).isEqualByComparingTo("2680");
    assertThat(b.at()).isEqualTo(LONDON_OPEN.plusSeconds(20 * 60));
    assertThat(b.headline()).isEqualTo("Breakout up");
  }

  @Test
  void aBreakoutFiresOnceAndAWeakOneNotAtAll() {
    assertThat(read(m5(3, "2660", "2664", "2656", "2661.5")))
        .as("body 1.5 of an 8-point candle is weak")
        .isEmpty();
    assertThat(read(m5(3, "2659", "2664", "2658", "2663"), m5(4, "2663", "2668", "2662", "2667")))
        .as("the second close above is not new")
        .isEmpty();
  }

  @Test
  void aPokeAboveThatClosesBackInsideIsAFakeOutShort() {
    OpeningBellSetup b = read(m5(3, "2661", "2663", "2654", "2655")).orElseThrow();

    assertThat(b.kind()).isEqualTo(OpeningBellKind.FAKEOUT);
    assertThat(b.direction()).isEqualTo(Direction.SHORT);
    // Stop past the 2663 poke plus 1 point; the close is at the middle, so aim for the low.
    assertThat(b.stop()).isEqualByComparingTo("2664");
    assertThat(b.target1()).isEqualByComparingTo("2650");
    assertThat(b.target2()).isEqualByComparingTo("2645");
  }

  @Test
  void aFailedBreakoutTurnsIntoAFakeOut() {
    OpeningBellSetup b =
        read(m5(3, "2659", "2664", "2658", "2663"), m5(4, "2663", "2663.5", "2657", "2658"))
            .orElseThrow();

    assertThat(b.kind()).isEqualTo(OpeningBellKind.FAKEOUT);
    assertThat(b.direction()).isEqualTo(Direction.SHORT);
    assertThat(b.stop()).isEqualByComparingTo("2665");
    assertThat(b.target1()).isEqualByComparingTo("2655");
    assertThat(b.target2()).isEqualByComparingTo("2650");
  }

  @Test
  void aPokeBelowThatClosesBackInsideIsAFakeOutLong() {
    OpeningBellSetup b = read(m5(3, "2650", "2656", "2647", "2655.5")).orElseThrow();

    assertThat(b.kind()).isEqualTo(OpeningBellKind.FAKEOUT);
    assertThat(b.direction()).isEqualTo(Direction.LONG);
    assertThat(b.stop()).isEqualByComparingTo("2646");
    assertThat(b.headline()).isEqualTo("Fake-out below, back inside");
  }

  @Test
  void quietCandlesInsideTheRangeGiveNothing() {
    assertThat(read(m5(3, "2654", "2657", "2653", "2656"))).isEmpty();
  }
}
