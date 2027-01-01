package ai.tradepilot.indexes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The state of the day and the option prices shown. */
class IndexMarketDataTest {

  private static final Instant FRIDAY_OPEN = Instant.parse("2027-01-01T03:45:00Z");

  @Test
  void usesTheOfficialCloseOnceTheDayIsOver() {
    IndexMarketData.MarketState during = data("2027-01-01T05:00:00Z", false).state(Fixtures.NIFTY);
    assertThat(during.open()).isTrue();
    assertThat(during.nextOpen()).isNull();
    assertThat(during.last()).isEqualTo(25_310);
    assertThat(during.previousClose()).isEqualTo(25_000);

    IndexMarketData.MarketState after = data("2027-01-02T05:00:00Z", false).state(Fixtures.NIFTY);
    assertThat(after.open()).isFalse();
    assertThat(after.nextOpen()).isEqualTo("2027-01-04T03:45:00Z");
    assertThat(after.last()).isEqualTo(25_275.5);
    assertThat(after.dayHigh()).isEqualTo(25_400);
    assertThat(after.openingHigh()).isEqualTo(25_316);
  }

  @Test
  void pricesOptionsAroundTheIndexForTheNextExpiry() {
    IndexMarketData.OptionChain chain =
        data("2027-01-02T05:00:00Z", false).optionChain(Fixtures.NIFTY).orElseThrow();
    assertThat(chain.expiry()).isEqualTo(LocalDate.of(2027, 1, 5));
    assertThat(chain.spot()).isEqualTo(25_275.5);
    assertThat(chain.strikes()).hasSize(13);
    IndexMarketData.Strike middle = chain.strikes().get(6);
    assertThat(middle.strike()).isEqualTo(25_300);
    assertThat(middle.call() - middle.put()).isCloseTo(-24.5, within(0.01));
    assertThat(middle.callDayLoss()).isPositive();
  }

  @Test
  void saysNothingWhenTheFeedFails() {
    IndexMarketData data = data("2027-01-01T05:00:00Z", true);
    assertThat(data.state(Fixtures.NIFTY).last()).isNull();
    assertThat(data.optionChain(Fixtures.NIFTY)).isEmpty();
    assertThat(data.candles(Fixtures.NIFTY, CandleInterval.M5)).isEmpty();
  }

  /** Friday 1 January with 30 minutes of prices, looked at from a moment. */
  private static IndexMarketData data(String now, boolean broken) {
    List<Candle> minutes = new ArrayList<>();
    for (int m = 0; m < 30; m++) {
      double price = m < 15 ? 25_315 : 25_310;
      minutes.add(new Candle(FRIDAY_OPEN.plusSeconds(60L * m), price, price + 1, price - 1, price));
    }
    List<Candle> days = new ArrayList<>();
    for (DayBar day : Fixtures.quietBefore(Fixtures.FRIDAY)) {
      Instant start = day.day().atStartOfDay(TradingDays.INDIA).toInstant();
      days.add(new Candle(start, 25_000, 25_100, 24_900, 25_000));
    }
    Instant friday = Fixtures.FRIDAY.atStartOfDay(TradingDays.INDIA).toInstant();
    days.add(new Candle(friday, 25_315, 25_400, 25_200, 25_275.5));
    IndexCandles feed =
        (symbol, interval) -> {
          if (broken) {
            throw new IllegalStateException("down");
          }
          return interval == CandleInterval.D1
              ? days
              : symbol.equals("^NSEI") ? minutes : List.of(new Candle(FRIDAY_OPEN, 14, 14, 14, 14));
        };
    return new IndexMarketData(
        feed,
        Fixtures.settings(),
        PaperFixtures.options(),
        Clock.fixed(Instant.parse(now), ZoneOffset.UTC));
  }
}
