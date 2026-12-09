package ai.tradepilot.exchange.delta;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.common.domain.Ticker;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

/** Unit tests for {@link TickerAssembler}: merge and ordering rules, no network. */
class TickerAssemblerTest {

  private static final Instant T0 = Instant.parse("2026-12-07T10:00:00Z");

  private final MutableClock clock = new MutableClock(T0);
  private final TickerAssembler assembler =
      new TickerAssembler(clock, TickerAssembler.DEFAULT_FAST_SOURCE_TTL);

  @Test
  void passesTheFirstFullTickerThrough() {
    Ticker full = ticker("100", "99", "101", T0);

    assertThat(assembler.onTicker(full)).isEqualTo(full);
  }

  @Test
  void dropsFastUpdatesBeforeAFullTickerIsKnown() {
    assertThat(assembler.onTopOfBook(book("99", "101", T0))).isEmpty();
    assertThat(assembler.onTrade(trade("100", T0))).isEmpty();
  }

  @Test
  void patchesQuotesAndLastPriceKeepingMarkAndVolume() {
    assembler.onTicker(ticker("100", "99", "101", T0));

    Ticker afterBook = assembler.onTopOfBook(book("100", "102", T0.plusMillis(100))).orElseThrow();
    Ticker afterTrade = assembler.onTrade(trade("102", T0.plusMillis(200))).orElseThrow();

    assertThat(afterBook.bestBid()).isEqualByComparingTo("100");
    assertThat(afterBook.bestAsk()).isEqualByComparingTo("102");
    assertThat(afterBook.lastPrice()).isEqualByComparingTo("100");
    assertThat(afterTrade.lastPrice()).isEqualByComparingTo("102");
    assertThat(afterTrade.bestAsk()).isEqualByComparingTo("102");
    assertThat(afterTrade.markPrice()).isEqualByComparingTo("100.5");
    assertThat(afterTrade.volume24h()).isEqualByComparingTo("5000");
    assertThat(afterTrade.timestamp()).isEqualTo(T0.plusMillis(200));
  }

  @Test
  void anOlderTickerSnapshotDoesNotRollBackFasterFields() {
    assembler.onTicker(ticker("100", "99", "101", T0));
    assembler.onTopOfBook(book("105", "106", T0.plusSeconds(3)));
    assembler.onTrade(trade("105.5", T0.plusSeconds(3)));

    // Delta's 5-second snapshot was taken before the fast updates above.
    Ticker merged = assembler.onTicker(ticker("101", "100", "102", T0.plusSeconds(2)));

    assertThat(merged.lastPrice()).isEqualByComparingTo("105.5");
    assertThat(merged.bestBid()).isEqualByComparingTo("105");
    assertThat(merged.bestAsk()).isEqualByComparingTo("106");
    assertThat(merged.timestamp()).isEqualTo(T0.plusSeconds(3));
  }

  @Test
  void aNewerTickerSnapshotReplacesFieldsNoFastChannelOwns() {
    assembler.onTicker(ticker("100", "99", "101", T0));

    Ticker merged = assembler.onTicker(ticker("104", "103", "105", T0.plusSeconds(5)));

    assertThat(merged).isEqualTo(ticker("104", "103", "105", T0.plusSeconds(5)));
  }

  @Test
  void onceTradesFlowTheTickerCloseNeverSetsTheLastPrice() {
    // Delta testnet: the 5-second ticker close was ~50 away from the trades, so the price flipped.
    assembler.onTicker(ticker("50456", "50450", "50460", T0));
    assembler.onTrade(trade("50483", T0.plusSeconds(1)));
    clock.advance(Duration.ofMinutes(5));

    Ticker merged = assembler.onTicker(ticker("50430", "50425", "50435", T0.plusSeconds(5)));

    assertThat(merged.lastPrice()).isEqualByComparingTo("50483");
    assertThat(merged.volume24h()).isEqualByComparingTo("5000");
  }

  @Test
  void theTickerLeavesMarkPriceQuotesAloneWhileTheChannelIsLive() {
    assembler.onTicker(ticker("100", "99", "101", T0));
    assembler.onMarkPrice(mark("100.7", "100.5", "101", T0.plusSeconds(1)));
    clock.advance(Duration.ofSeconds(14));

    Ticker merged = assembler.onTicker(ticker("100", "90", "110", T0.plusSeconds(5)));

    assertThat(merged.bestBid()).isEqualByComparingTo("100.5");
    assertThat(merged.bestAsk()).isEqualByComparingTo("101");
    assertThat(merged.markPrice()).isEqualByComparingTo("100.7");
  }

  @Test
  void theTickerTakesQuotesBackWhenTheFastChannelGoesQuiet() {
    assembler.onTicker(ticker("100", "99", "101", T0));
    assembler.onMarkPrice(mark("100.7", "100.5", "101", T0.plusSeconds(1)));
    clock.advance(TickerAssembler.DEFAULT_FAST_SOURCE_TTL);

    Ticker merged = assembler.onTicker(ticker("100", "90", "110", T0.plusSeconds(20)));

    assertThat(merged.bestBid()).isEqualByComparingTo("90");
    assertThat(merged.bestAsk()).isEqualByComparingTo("110");
    assertThat(merged.markPrice()).isEqualByComparingTo("100.5");
  }

  @Test
  void ignoresOutOfOrderFastUpdates() {
    assembler.onTicker(ticker("100", "99", "101", T0));
    assembler.onTrade(trade("103", T0.plusSeconds(2)));
    assembler.onTopOfBook(book("102", "104", T0.plusSeconds(2)));

    assertThat(assembler.onTrade(trade("98", T0.plusSeconds(1)))).isEmpty();
    assertThat(assembler.onTopOfBook(book("97", "98", T0.plusSeconds(1)))).isEmpty();
  }

  @Test
  void markPriceUpdatesMarkAndQuotes() {
    assembler.onTicker(ticker("100", "99", "101", T0));

    Ticker merged =
        assembler.onMarkPrice(mark("100.7", "100.5", "101", T0.plusSeconds(1))).orElseThrow();

    assertThat(merged.markPrice()).isEqualByComparingTo("100.7");
    assertThat(merged.bestBid()).isEqualByComparingTo("100.5");
    assertThat(merged.lastPrice()).isEqualByComparingTo("100");
    // The 5-second ticker taken before it must not roll the quotes back.
    Ticker older = assembler.onTicker(ticker("100", "98", "102", T0.plusMillis(500)));
    assertThat(older.bestBid()).isEqualByComparingTo("100.5");
    assertThat(older.markPrice()).isEqualByComparingTo("100.7");
  }

  @Test
  void appliesUpdatesWithoutTimestamp() {
    assembler.onTicker(ticker("100", "99", "101", T0));

    Ticker merged = assembler.onTrade(trade("101", null)).orElseThrow();

    assertThat(merged.lastPrice()).isEqualByComparingTo("101");
    assertThat(merged.timestamp()).isEqualTo(T0);
  }

  private static Ticker ticker(String last, String bid, String ask, Instant at) {
    return new Ticker(
        "BTCUSD",
        new BigDecimal(last),
        new BigDecimal("100.5"),
        new BigDecimal(bid),
        new BigDecimal(ask),
        new BigDecimal("5000"),
        at);
  }

  private static DeltaWsMessage.MarkPrice mark(String mark, String bid, String ask, Instant at) {
    return new DeltaWsMessage.MarkPrice(
        "BTCUSD", new BigDecimal(mark), new BigDecimal(bid), new BigDecimal(ask), at);
  }

  private static DeltaWsMessage.TopOfBook book(String bid, String ask, Instant at) {
    return new DeltaWsMessage.TopOfBook("BTCUSD", new BigDecimal(bid), new BigDecimal(ask), at);
  }

  private static DeltaWsMessage.Trade trade(String price, Instant at) {
    return new DeltaWsMessage.Trade("BTCUSD", new BigDecimal(price), at);
  }

  /** Test clock that only moves when told to. */
  private static final class MutableClock extends Clock {
    private Instant now;

    MutableClock(Instant start) {
      this.now = start;
    }

    void advance(Duration step) {
      now = now.plus(step);
    }

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return this;
    }

    @Override
    public Instant instant() {
      return now;
    }
  }
}
