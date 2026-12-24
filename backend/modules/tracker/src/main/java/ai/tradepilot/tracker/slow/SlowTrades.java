package ai.tradepilot.tracker.slow;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.CandleClosedEvent;
import ai.tradepilot.marketdata.CandleRepository;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

/**
 * Follows the slow rule on new prices (ADR-0130).
 *
 * <p>Each closed 1 hour candle wakes it up. It then goes through every stored candle since the last
 * one it checked, so hours the computer slept are caught up in order. Nothing is repeated when a
 * step is run twice: a trade is only opened from a candle after the previous trade ended.
 *
 * <p>These are practice trades. This module has no access to the exchange, so it cannot place an
 * order on any account.
 */
@Service
public class SlowTrades {

  private static final Logger log = LoggerFactory.getLogger(SlowTrades.class);

  private final SlowTradeRepository repository;
  private final CandleRepository candles;
  private final SlowTradeSettings settings;
  private final Clock clock;

  /**
   * @param repository stored trades, switch and checkpoints
   * @param candles stored candles
   * @param settings the rule's numbers and costs
   * @param clock time source
   */
  public SlowTrades(
      SlowTradeRepository repository,
      CandleRepository candles,
      SlowTradeSettings settings,
      Clock clock) {
    this.repository = repository;
    this.candles = candles;
    this.settings = settings;
    this.clock = clock;
  }

  /**
   * Whether new practice trades may start.
   *
   * @return the trader's choice, or the configured start value
   */
  public boolean enabled() {
    return repository.findEnabled().orElse(settings.enabled());
  }

  /**
   * Switches new practice trades on or off. An open one is followed to its end either way, so the
   * record has no unfinished trades left out.
   *
   * @param enabled {@code true} to let new trades start
   */
  public void switchTo(boolean enabled) {
    repository.saveEnabled(enabled, clock.instant());
    log.info("Slow practice trades switched {}", enabled ? "on" : "off");
  }

  /**
   * Every trade, newest first.
   *
   * @return all trades
   */
  public List<SlowTrade> trades() {
    return repository.findAll();
  }

  /**
   * The newest candle checked per instrument.
   *
   * @return the checkpoints
   */
  public List<SlowTradeCheckpoint> checkpoints() {
    return repository.findCheckpoints();
  }

  /**
   * Continues the rule when a 1 hour candle closes. A failure is only logged: the same candles are
   * tried again after the next close, and the autopilot, which hears of the same close, goes on.
   *
   * @param event the closed candle; a late one counts too, as nothing here trades on its price
   */
  @EventListener
  public void onCandleClosed(CandleClosedEvent event) {
    Candle candle = event.candle();
    if (candle.timeframe() != Timeframe.H1 || !settings.symbols().contains(candle.symbol())) {
      return;
    }
    try {
      catchUp(candle);
    } catch (RuntimeException e) {
      log.error("Slow practice trades of {} not updated, will retry next hour", candle.symbol(), e);
    }
  }

  /** Goes through every candle after the last one checked, up to {@code newest}. */
  private synchronized void catchUp(Candle newest) {
    String symbol = newest.symbol();
    Optional<SlowTradeCheckpoint> last =
        repository.findCheckpoints().stream().filter(c -> c.symbol().equals(symbol)).findFirst();
    if (last.isEmpty()) {
      repository.saveCheckpoint(checkpoint(newest));
      log.info("Slow practice trades of {} start from {}", symbol, newest.closeTime());
      return;
    }
    int fresh =
        candles
            .findRange(
                symbol,
                Timeframe.H1,
                last.get().openTime().plus(Timeframe.H1.duration()),
                newest.closeTime())
            .size();
    if (fresh == 0) {
      return;
    }
    List<Candle> all =
        candles.findLatest(
            symbol, Timeframe.H1, newest.closeTime(), settings.candlesNeeded() + fresh);
    boolean on = enabled();
    SlowTrade trade = repository.findNewest(symbol).orElse(null);
    for (int i = Math.max(0, all.size() - fresh); i < all.size(); i++) {
      trade = step(all, i, trade, on);
      repository.saveCheckpoint(checkpoint(all.get(i)));
    }
    log.debug("Slow practice trades of {} checked {} candle(s)", symbol, fresh);
  }

  /** One closed candle: maybe open a trade at its open, then check its stop and target. */
  private SlowTrade step(List<Candle> all, int index, SlowTrade newest, boolean on) {
    SlowTrade trade = newest;
    if (trade == null || !trade.isOpen()) {
      Optional<Direction> direction =
          on && index > 0 && isAfter(trade, all.get(index - 1))
              ? SlowTradeRules.breakout(all, index - 1, settings)
              : Optional.empty();
      if (direction.isEmpty()) {
        return trade;
      }
      trade = repository.save(SlowTradeRules.open(all, index - 1, direction.get(), settings));
      log.info(
          "Slow practice trade {} opened: {} {} at {}, stop {}, target {}",
          trade.id(),
          trade.symbol(),
          trade.direction(),
          trade.entry(),
          trade.stop(),
          trade.target());
    }
    SlowTrade checked = SlowTradeRules.check(trade, all.get(index), settings);
    if (!checked.isOpen()) {
      checked = repository.save(checked);
      log.info(
          "Slow practice trade {} ended {}: {} times the amount risked, after costs",
          checked.id(),
          checked.status(),
          checked.resultR());
    }
    return checked;
  }

  /** Whether a candle began after the previous trade ended, so it may start the next one. */
  private static boolean isAfter(SlowTrade previous, Candle candle) {
    return previous == null || !candle.openTime().isBefore(previous.closedAt());
  }

  /** The checkpoint for a candle. */
  private static SlowTradeCheckpoint checkpoint(Candle candle) {
    return new SlowTradeCheckpoint(candle.symbol(), candle.openTime(), candle.close());
  }
}
