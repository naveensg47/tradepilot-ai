package ai.tradepilot.backtest.research.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.Test;

/** Funding settlements: real history is signed, missing history always costs, stress only costs. */
class FundingRatesTest {

  private static final long H8 = 8 * 3600;

  @Test
  void withRealHistoryLongsPayAndShortsReceiveAPositiveRate() {
    FundingRates rates = new FundingRates(new long[] {0, H8}, new double[] {0.001, 0.002}, 0, H8);

    // Open from 01:00 to 17:00: settlements at 08:00 (rate 0.002) and 16:00 (still 0.002).
    assertThat(rates.paid(1, 3600, 17 * 3600, 1000)).isCloseTo(4.0, within(1e-9));
    assertThat(rates.paid(-1, 3600, 17 * 3600, 1000)).isCloseTo(-4.0, within(1e-9));
  }

  @Test
  void aTradeClosedBeforeTheNextSettlementPaysNothing() {
    FundingRates rates = FundingRates.flat(0.001, H8);

    assertThat(rates.paid(1, 3600, 7 * 3600, 1000)).isZero();
  }

  @Test
  void withoutHistoryTheFallbackIsChargedToBothSides() {
    FundingRates rates = FundingRates.flat(0.0001, H8);

    assertThat(rates.paid(1, 0, H8, 1000)).isCloseTo(0.1, within(1e-9));
    assertThat(rates.paid(-1, 0, H8, 1000)).isCloseTo(0.1, within(1e-9));
    assertThat(rates.hasHistory()).isFalse();
  }

  @Test
  void stressNeverEarnsMoreFunding() {
    FundingRates rates = new FundingRates(new long[] {0}, new double[] {0.001}, 0, H8);
    FundingRates stressed = rates.stressed(1.5);

    // A short receives 1 point normally; under stress it receives 0.5 less.
    assertThat(stressed.paid(-1, 0, H8, 1000)).isCloseTo(-0.5, within(1e-9));
    assertThat(stressed.paid(1, 0, H8, 1000)).isCloseTo(1.5, within(1e-9));
  }
}
