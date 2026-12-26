package ai.tradepilot.backtest.aitest;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.indicator.IndicatorSnapshot;
import ai.tradepilot.analysis.judge.SetupRequest;
import ai.tradepilot.analysis.regime.MarketRegime;
import ai.tradepilot.analysis.regime.RegimeAssessment;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Funding and open interest as they were known at a past moment (ADR-0141). */
class PastInputsTest {

  private static final Instant AT = PastFixtures.START.plus(Duration.ofHours(30)).plusSeconds(900);

  /** Hour {@code i} closes at {@code i + 1}. */
  private static List<Candle> hours(int count) {
    List<Candle> out = new ArrayList<>();
    for (int i = 0; i < count; i++) {
      out.add(
          PastFixtures.candle(
              Timeframe.H1,
              PastFixtures.START.plus(Duration.ofHours(i)),
              i + 1,
              i + 1,
              i + 1,
              i + 1));
    }
    return out;
  }

  private static SetupRequest read() {
    Candle last = PastFixtures.candle(Timeframe.M5, AT.minusSeconds(300), 100, 100, 100, 100);
    return new SetupRequest(
        PastFixtures.GOLD,
        Timeframe.M5,
        last.openTime(),
        new RegimeAssessment(MarketRegime.RANGING, "flat", 3),
        new IndicatorSnapshot(
            100, 100, 100, 100, 0.4, 50, 1, 1, 0, 15, 20, 20, 1, 1, 50, 2, 40, 0.7, 1.3, 101, 99,
            1.1, 0.1, 99, 101, 101, 99),
        null,
        List.of(last),
        null,
        null,
        "chart",
        "limits",
        null);
  }

  @Test
  void usesOnlyHoursThatHadEndedAndTheExchangesUnits() {
    // Hour 30 is still open at the moment, so the last known one is hour 29, which closed at 30.
    SetupRequest read =
        new PastInputs(PastFixtures.INSTRUMENT, hours(48), hours(48), null).addTo(read(), AT);

    var stats = read.derivatives();
    assertThat(stats.fundingRatePct()).isEqualByComparingTo("30");
    assertThat(stats.openInterestContracts()).isEqualByComparingTo("30000"); // 0.001 a contract
    assertThat(stats.openInterestUsd()).isEqualByComparingTo("3000");
    assertThat(stats.openInterestChangeUsd6h()).isEqualByComparingTo("600");
    assertThat(read.priceAction()).isEqualTo("chart");
    assertThat(read.brief()).isEqualTo("limits");
    assertThat(read.marketInputs()).isNull();
  }

  @Test
  void aGapInTheHistoryIsMissingNotOld() {
    SetupRequest read =
        new PastInputs(PastFixtures.INSTRUMENT, hours(20), List.of(), null).addTo(read(), AT);

    assertThat(read.derivatives()).isNull();
  }
}
