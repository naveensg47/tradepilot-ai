package ai.tradepilot.indexes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** Option prices, charges and expiry days. */
class OptionMathTest {

  private static final LocalDate EXPIRY = LocalDate.of(2027, 1, 5);

  @Test
  void pricesAnOptionLikeTheTextbook() {
    // Hull's example without interest: spot 100, strike 100, 20% volatility, one year.
    assertThat(OptionPricer.price(100, 100, 0.2, 1, true)).isCloseTo(7.9656, within(0.001));
    assertThat(OptionPricer.price(100, 100, 0.2, 1, false)).isCloseTo(7.9656, within(0.001));
    // A call and a put differ by what the strike is away from the price.
    double call = OptionPricer.price(25_300, 25_000, 0.12, 0.02, true);
    double put = OptionPricer.price(25_300, 25_000, 0.12, 0.02, false);
    assertThat(call - put).isCloseTo(300, within(0.01));
    assertThat(OptionPricer.price(25_300, 25_000, 0.12, 0, true)).isEqualTo(300);
    assertThat(OptionPricer.price(25_300, 25_000, 0.12, 0, false)).isZero();
  }

  @Test
  void timeRunsOutAtTheCloseOfTheExpiryDay() {
    assertThat(OptionPricer.years(0, 375)).isZero();
    assertThat(OptionPricer.years(1, 375)).isCloseTo(1 / 252.0, within(1e-9));
    assertThat(OptionPricer.years(0, 0)).isLessThan(OptionPricer.years(1, 375));
  }

  @Test
  void chargesAScalpLikeZerodha() {
    // Bought for 6,500 and sold for 7,800: two orders of 20, 18% tax on services, 0.15% on the
    // sale.
    OptionLeg leg = leg(Side.BUY, "100", "120");
    BigDecimal charges = OptionCosts.charges(List.of(leg), 65, false);
    assertThat(charges).isEqualByComparingTo("65.11");
  }

  @Test
  void chargesNoOrderForAnOptionThatRunsOut() {
    BigDecimal worthless = OptionCosts.charges(List.of(leg(Side.BUY, "100", "0")), 65, true);
    BigDecimal sold = OptionCosts.charges(List.of(leg(Side.BUY, "100", "0")), 65, false);
    assertThat(worthless).isLessThan(sold);
  }

  @Test
  void theGapBetweenPricesAlwaysCosts() {
    assertThat(OptionCosts.filled(100, true)).isEqualByComparingTo("100.20");
    assertThat(OptionCosts.filled(100, false)).isEqualByComparingTo("99.80");
    assertThat(OptionCosts.filled(0, false)).isEqualByComparingTo("0.05");
  }

  @Test
  void expiryMovesToTheDayBeforeAHoliday() {
    TradingDays days = new TradingDays(Set.of(LocalDate.of(2027, 1, 26)));
    LocalDate friday = LocalDate.of(2027, 1, 22);
    assertThat(days.expiry(friday, DayOfWeek.TUESDAY, 0)).isEqualTo("2027-01-25");
    assertThat(days.expiry(LocalDate.of(2027, 1, 25), DayOfWeek.TUESDAY, 1))
        .isEqualTo("2027-02-02");
    // On the expiry day itself the options still trade.
    assertThat(days.expiry(EXPIRY, DayOfWeek.TUESDAY, 0)).isEqualTo(EXPIRY);
    assertThat(days.expiry(EXPIRY, DayOfWeek.TUESDAY, 1)).isEqualTo("2027-01-12");
    assertThat(days.between(friday, LocalDate.of(2027, 1, 27))).isEqualTo(2);
  }

  @Test
  void hourCandlesCountFromTheOpening() {
    Instant at = Instant.parse("2027-01-04T05:10:20Z"); // 10:40 in India
    assertThat(CandleInterval.H1.startOf(at)).isEqualTo("2027-01-04T04:45:00Z");
    assertThat(CandleInterval.M5.startOf(at)).isEqualTo("2027-01-04T05:10:00Z");
  }

  /** One call with an entry and a last price. */
  private static OptionLeg leg(Side side, String entry, String last) {
    return new OptionLeg(side, true, 25_000, EXPIRY, new BigDecimal(entry), new BigDecimal(last));
  }
}
