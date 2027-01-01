package ai.tradepilot.marketdata.orderflow;

import ai.tradepilot.common.domain.TakerTrade;
import ai.tradepilot.common.exchange.RecentTradesSource;
import ai.tradepilot.common.schedule.SlowJobs;
import ai.tradepilot.marketdata.orderflow.OrderFlowReading.Control;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * The buyers vs sellers meter (ADR-0079). Every few seconds it reads each instrument's newest
 * real-market trades, keeps the ones from the last {@link OrderFlowSettings#window()} and works out
 * the buyers' and sellers' share of the volume.
 *
 * <p>In memory only: after a restart the meter is full again within one window. Thread-safe: the
 * poller writes under a per-instrument lock, readers get an immutable reading.
 */
@Component
public class OrderFlowMeter {

  private static final Logger log = LoggerFactory.getLogger(OrderFlowMeter.class);

  private final OrderFlowSettings settings;
  private final RecentTradesSource source;
  private final Clock clock;
  private final Map<String, Tape> tapes = new ConcurrentHashMap<>();
  private final Map<String, Control> lastControl = new ConcurrentHashMap<>();

  /**
   * @param settings window and thresholds
   * @param source the real market's public tape
   * @param clock time source
   */
  public OrderFlowMeter(OrderFlowSettings settings, RecentTradesSource source, Clock clock) {
    this.settings = settings;
    this.source = source;
    this.clock = clock;
  }

  /**
   * The settings.
   *
   * @return window and thresholds
   */
  public OrderFlowSettings settings() {
    return settings;
  }

  /** Reads the tape of every instrument; a failure is logged and the next poll tries again. */
  @Scheduled(
      scheduler = SlowJobs.SCHEDULER,
      fixedDelayString = "${tradepilot.marketdata.order-flow.poll-every:3s}",
      initialDelayString = "${tradepilot.marketdata.order-flow.poll-every:3s}")
  public void poll() {
    if (!settings.enabled()) {
      return;
    }
    for (String symbol : settings.symbols()) {
      try {
        record(symbol, source.recent(symbol));
      } catch (RuntimeException e) {
        log.debug("Order flow: {} tape unavailable: {}", symbol, e.getMessage());
      }
    }
  }

  /**
   * Adds trades to an instrument's tape, ignoring ones already counted, and drops the ones older
   * than the window.
   *
   * @param symbol instrument
   * @param trades newest trades, in any order
   */
  public void record(String symbol, List<TakerTrade> trades) {
    Tape tape = tapes.computeIfAbsent(symbol, s -> new Tape());
    synchronized (tape) {
      tape.addAll(trades);
      tape.trim(clock.instant().minus(settings.window()));
    }
    reading(symbol).ifPresent(this::logChange);
  }

  /**
   * Who is pushing an instrument now.
   *
   * @param symbol instrument
   * @return the reading, or empty when the meter is off, does not read the instrument, or has not
   *     read its tape yet
   */
  public Optional<OrderFlowReading> reading(String symbol) {
    if (!settings.enabled() || !settings.symbols().contains(symbol)) {
      return Optional.empty();
    }
    Tape tape = tapes.get(symbol);
    if (tape == null) {
      return Optional.empty();
    }
    Instant now = clock.instant();
    BigDecimal buy = BigDecimal.ZERO;
    BigDecimal sell = BigDecimal.ZERO;
    int count = 0;
    synchronized (tape) {
      tape.trim(now.minus(settings.window()));
      for (TakerTrade t : tape.trades) {
        if (t.side() == TakerTrade.Side.BUY) {
          buy = buy.add(t.size());
        } else {
          sell = sell.add(t.size());
        }
        count++;
      }
    }
    return Optional.of(read(symbol, buy, sell, count, now));
  }

  /** Works out the shares and who is in control. */
  private OrderFlowReading read(
      String symbol, BigDecimal buy, BigDecimal sell, int count, Instant now) {
    BigDecimal total = buy.add(sell);
    int buyPercent =
        total.signum() == 0
            ? 50
            : buy.multiply(BigDecimal.valueOf(100))
                .divide(total, 0, RoundingMode.HALF_UP)
                .intValue();
    int sellPercent = 100 - buyPercent;
    Control control;
    if (count < settings.minTrades()) {
      control = Control.TOO_QUIET;
    } else if (buyPercent >= settings.controlPercent()) {
      control = Control.BUYERS;
    } else if (sellPercent >= settings.controlPercent()) {
      control = Control.SELLERS;
    } else {
      control = Control.BALANCED;
    }
    return new OrderFlowReading(
        symbol,
        buyPercent,
        sellPercent,
        buy,
        sell,
        count,
        settings.window(),
        control,
        settings.controlPercent(),
        now);
  }

  /** Logs when control changes hands, so the log shows the flow without a line every poll. */
  private void logChange(OrderFlowReading r) {
    Control before = lastControl.put(r.symbol(), r.control());
    if (before != r.control()) {
      log.info("Order flow {}: {}", r.symbol(), r.describe());
    }
  }

  /**
   * One instrument's recent trades, oldest first. Delta stamps trades to the second, so two real
   * trades can look the same (same second, price, size and side). Each poll is therefore compared
   * by count: a key seen three times now and twice before adds one trade.
   */
  private static final class Tape {
    private final Deque<TakerTrade> trades = new ArrayDeque<>();
    private final Map<String, Integer> counted = new HashMap<>();

    /** Adds the trades of one poll that were not counted before. */
    void addAll(List<TakerTrade> poll) {
      Map<String, Integer> now = new HashMap<>();
      List<TakerTrade> sorted = poll.stream().sorted(Comparator.comparing(TakerTrade::at)).toList();
      for (TakerTrade t : sorted) {
        String k = key(t);
        int seenNow = now.merge(k, 1, Integer::sum);
        if (seenNow > counted.getOrDefault(k, 0)) {
          counted.put(k, seenNow);
          trades.addLast(t);
        }
      }
    }

    /** Drops trades older than {@code from}. */
    void trim(Instant from) {
      while (!trades.isEmpty() && trades.peekFirst().at().isBefore(from)) {
        String k = key(trades.pollFirst());
        counted.computeIfPresent(k, (key, n) -> n > 1 ? n - 1 : null);
      }
    }

    /** Same second, price, size and side. */
    private static String key(TakerTrade t) {
      return t.at().toString()
          + '|'
          + t.price().toPlainString()
          + '|'
          + t.size().toPlainString()
          + '|'
          + t.side();
    }
  }
}
