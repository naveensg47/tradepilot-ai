package ai.tradepilot.tracker.slow;

import static ai.tradepilot.tracker.slow.SlowCandles.SYMBOL;
import static ai.tradepilot.tracker.slow.SlowCandles.candle;
import static ai.tradepilot.tracker.slow.SlowCandles.flat;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.CandleClosedEvent;
import ai.tradepilot.marketdata.CandleRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Unit tests of {@link SlowTrades} on stored candles, with an in-memory repository. */
class SlowTradesTest {

  private static final int NEEDED = SlowCandles.SETTINGS.candlesNeeded();

  private final List<Candle> stored = new ArrayList<>(flat(NEEDED));
  private final InMemory repository = new InMemory();
  private final CandleRepository candles = mock(CandleRepository.class);
  private SlowTrades slowTrades;

  @BeforeEach
  void setUp() {
    when(candles.findRange(eq(SYMBOL), eq(Timeframe.H1), any(), any()))
        .thenAnswer(call ->
            stored.stream()
                .filter(c -> !c.openTime().isBefore(call.getArgument(2)))
                .filter(c -> c.openTime().isBefore(call.getArgument(3)))
                .toList());
    when(candles.findLatest(eq(SYMBOL), eq(Timeframe.H1), any(), anyInt()))
        .thenAnswer(call -> {
          List<Candle> before =
              stored.stream().filter(c -> c.openTime().isBefore(call.getArgument(2))).toList();
          int limit = call.getArgument(3);
          return before.subList(Math.max(0, before.size() - limit), before.size());
        });
    slowTrades = new SlowTrades(repository, candles, SlowCandles.SETTINGS, Clock.systemUTC());
  }

  @Test
  void startsFromNowAndNotFromOldBreakouts() {
    stored.set(NEEDED - 2, candle(NEEDED - 2, 100, 112, 99, 111));
    announceNewest();
    assertThat(repository.trades).isEmpty();
    assertThat(slowTrades.checkpoints()).hasSize(1);
  }

  @Test
  void catchesUpOnEveryHourTheComputerSlept() {
    announceNewest();
    // While asleep: a breakout, the entry at 106 (stop 76.x, target 120.x), the target, then calm.
    add(100, 106, 99, 105.5);
    add(106, 107, 105, 106);
    add(106, 125, 105, 122);
    add(122, 123, 121, 122);
    announceNewest();

    assertThat(repository.trades).hasSize(1);
    SlowTrade trade = repository.trades.getFirst();
    assertThat(trade.direction()).isEqualTo(Direction.LONG);
    assertThat(trade.entry()).isEqualByComparingTo("106");
    assertThat(trade.status()).isEqualTo(SlowTradeStatus.TARGET);
    assertThat(trade.closedAt()).isEqualTo(stored.get(NEEDED + 2).closeTime());
    assertThat(slowTrades.checkpoints().getFirst().openTime())
        .isEqualTo(stored.getLast().openTime());
  }

  @Test
  void theCandleThatEndsATradeDoesNotStartTheNextOne() {
    announceNewest();
    add(100, 106, 99, 105.5);
    add(106, 107, 105, 106);
    add(106, 125, 105, 124.5); // target, and itself a close at a new high
    add(124, 124.2, 123, 124);
    announceNewest();
    assertThat(repository.trades).hasSize(1);
  }

  @Test
  void theSameCandleTwiceChangesNothing() {
    announceNewest();
    add(100, 106, 99, 105.5);
    add(106, 107, 105, 106);
    announceNewest();
    announceNewest();
    assertThat(repository.trades).hasSize(1);
    assertThat(repository.trades.getFirst().isOpen()).isTrue();
  }

  @Test
  void switchedOffStartsNothingButFinishesAnOpenTrade() {
    announceNewest();
    add(100, 106, 99, 105.5);
    add(106, 107, 105, 106);
    announceNewest();
    slowTrades.switchTo(false);

    add(106, 125, 105, 122);
    add(122, 130, 121, 129);
    add(129, 130, 128, 129);
    announceNewest();

    assertThat(repository.trades).hasSize(1);
    assertThat(repository.trades.getFirst().status()).isEqualTo(SlowTradeStatus.TARGET);
  }

  @Test
  void ignoresOtherCandleSizes() {
    Candle hour = stored.getLast();
    Candle quarter =
        new Candle(
            SYMBOL,
            Timeframe.M15,
            hour.openTime(),
            hour.open(),
            hour.high(),
            hour.low(),
            hour.close(),
            hour.volume());
    slowTrades.onCandleClosed(new CandleClosedEvent(quarter, Instant.now()));
    assertThat(slowTrades.checkpoints()).isEmpty();
  }

  /** Stores the next hour. */
  private void add(double open, double high, double low, double close) {
    stored.add(candle(stored.size(), open, high, low, close));
  }

  /** Tells the service that the newest stored candle closed. */
  private void announceNewest() {
    slowTrades.onCandleClosed(new CandleClosedEvent(stored.getLast(), Instant.now(), true));
  }

  /** Keeps everything in memory, like the database tables do. */
  private static final class InMemory implements SlowTradeRepository {
    private final List<SlowTrade> trades = new ArrayList<>();
    private final Map<String, SlowTradeCheckpoint> checkpoints = new HashMap<>();
    private Boolean enabled;

    @Override
    public Optional<Boolean> findEnabled() {
      return Optional.ofNullable(enabled);
    }

    @Override
    public void saveEnabled(boolean value, Instant at) {
      enabled = value;
    }

    @Override
    public List<SlowTradeCheckpoint> findCheckpoints() {
      return List.copyOf(checkpoints.values());
    }

    @Override
    public void saveCheckpoint(SlowTradeCheckpoint checkpoint) {
      checkpoints.put(checkpoint.symbol(), checkpoint);
    }

    @Override
    public Optional<SlowTrade> findNewest(String symbol) {
      return trades.stream().max(Comparator.comparing(SlowTrade::openedAt));
    }

    @Override
    public List<SlowTrade> findAll() {
      return trades;
    }

    @Override
    public SlowTrade save(SlowTrade t) {
      long id = t.id() == null ? trades.size() + 1 : t.id();
      SlowTrade kept =
          new SlowTrade(
              id,
              t.symbol(),
              t.direction(),
              t.openedAt(),
              t.entry(),
              t.stop(),
              t.target(),
              t.dayRange(),
              t.status(),
              t.closedAt(),
              t.exitPrice(),
              t.costPoints(),
              t.resultR());
      if (t.id() == null) {
        trades.add(kept);
      } else {
        trades.set((int) id - 1, kept);
      }
      return kept;
    }
  }
}
