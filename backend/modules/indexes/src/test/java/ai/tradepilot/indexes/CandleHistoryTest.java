package ai.tradepilot.indexes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** What {@link CandleHistory} stores and returns. */
class CandleHistoryTest {

  private static final LocalDate MONDAY = LocalDate.of(2027, 1, 4);

  private final List<Candle> stored = new ArrayList<>();
  private final List<Candle> feed = new ArrayList<>();
  private boolean broken;

  @Test
  void addsNewCandlesToStoredOnesAndKeepsOnlyDaysThatAreOver() {
    stored.add(candle(MONDAY.minusDays(70), 9, 15, 100));
    stored.add(candle(MONDAY.minusDays(3), 9, 15, 200));
    feed.add(candle(MONDAY.minusDays(3), 9, 15, 999));
    feed.add(candle(MONDAY.minusDays(3), 9, 20, 201));
    feed.add(candle(MONDAY, 9, 15, 300));
    feed.add(candle(MONDAY, 9, 55, 301));

    // At 10:00 the candle of 9:55 has just closed, and Monday is not over.
    List<Candle> all = history(at(MONDAY, 10, 0)).all("^NSEI", CandleInterval.M5);
    assertThat(all).extracting(Candle::close).containsExactly(100.0, 200.0, 201.0, 300.0, 301.0);
    assertThat(stored).extracting(Candle::close).containsExactly(100.0, 200.0, 201.0);
    assertThat(history(at(MONDAY, 9, 59)).all("^NSEI", CandleInterval.M5)).hasSize(4);
  }

  @Test
  void livesOnStoredCandlesWhileTheFeedIsDown() {
    broken = true;
    CandleHistory history = history(at(MONDAY, 10, 0));
    assertThatThrownBy(() -> history.all("^NSEI", CandleInterval.M5))
        .isInstanceOf(IllegalStateException.class);
    stored.add(candle(MONDAY.minusDays(3), 9, 15, 200));
    assertThat(history.all("^NSEI", CandleInterval.M5)).hasSize(1);
  }

  private CandleHistory history(Instant now) {
    IndexCandles candles =
        new IndexCandles() {
          @Override
          public List<Candle> candles(String feedSymbol, CandleInterval interval) {
            if (broken) {
              throw new IllegalStateException("Down");
            }
            return feed;
          }

          @Override
          public List<Candle> longest(String feedSymbol, CandleInterval interval) {
            return candles(feedSymbol, interval);
          }
        };
    CandleArchive archive =
        new CandleArchive() {
          @Override
          public List<Candle> load(String feedSymbol, CandleInterval interval) {
            return List.copyOf(stored);
          }

          @Override
          public void keep(String feedSymbol, CandleInterval interval, List<Candle> added) {
            stored.addAll(added);
          }
        };
    return new CandleHistory(
        candles, archive, Fixtures.settings(), Clock.fixed(now, ZoneOffset.UTC));
  }

  private static Candle candle(LocalDate day, int hour, int minute, double price) {
    return new Candle(at(day, hour, minute), price, price, price, price);
  }

  private static Instant at(LocalDate day, int hour, int minute) {
    return day.atTime(LocalTime.of(hour, minute)).atZone(TradingDays.INDIA).toInstant();
  }
}
