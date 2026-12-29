package ai.tradepilot.execution.manager;

import ai.tradepilot.execution.trade.ExchangeRecheck;
import ai.tradepilot.execution.trade.TradeRepository;
import ai.tradepilot.risk.discipline.ExchangeSyncStatus;
import java.time.Duration;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Frees a market that only the sideways trial holds (ADR-0173). The exchange keeps one position per
 * market, so the trial's trade, one contract worth a few cents, used to keep every other trade out
 * for up to a day.
 *
 * <p>The market counts as free only when the exchange confirms it: the trial's trade is recorded as
 * finished and the account matches the exchange again, with no order left over. Until then nothing
 * new may start, so the two trades can never mix.
 */
@Component
public class TrialMakesWay {

  private static final Logger log = LoggerFactory.getLogger(TrialMakesWay.class);

  /** Checks of the exchange before giving up; a market order normally fills before the first. */
  private static final int TRIES = 6;

  private static final Duration PAUSE = Duration.ofSeconds(1);

  private final TradeManager manager;
  private final TradeRepository trades;
  private final ExchangeRecheck exchange;
  private final ExchangeSyncStatus sync;
  private final Duration pause;

  /**
   * @param manager ends the trial's trade
   * @param trades live trades
   * @param exchange compares them with the exchange at once
   * @param sync whether the account matches the exchange
   */
  @Autowired
  public TrialMakesWay(
      TradeManager manager,
      TradeRepository trades,
      ExchangeRecheck exchange,
      ExchangeSyncStatus sync) {
    this(manager, trades, exchange, sync, PAUSE);
  }

  /**
   * @param manager ends the trial's trade
   * @param trades live trades
   * @param exchange compares them with the exchange at once
   * @param sync whether the account matches the exchange
   * @param pause wait between two checks of the exchange
   */
  TrialMakesWay(
      TradeManager manager,
      TradeRepository trades,
      ExchangeRecheck exchange,
      ExchangeSyncStatus sync,
      Duration pause) {
    this.manager = manager;
    this.trades = trades;
    this.exchange = exchange;
    this.sync = sync;
    this.pause = pause;
  }

  /**
   * Ends the trial's trade on a market and waits until the exchange confirms the market is free.
   * Does nothing while the account does not match the exchange, or when another trade holds the
   * market.
   *
   * @param userId the account that wants the market
   * @param symbol the market
   * @return {@code true} when the market is free now
   */
  public boolean free(UUID userId, String symbol) {
    if (!sync.readyForEntry(userId)) {
      return false;
    }
    for (int i = 0; i < TRIES; i++) {
      try {
        // Asked again on each round: a waiting entry can fill just before it is cancelled.
        if (!manager.endTrialTrade(userId, symbol) && i == 0) {
          return false;
        }
      } catch (RuntimeException e) {
        log.warn("{}: could not end the trial trade yet: {}", symbol, e.getMessage());
      }
      try {
        exchange.reconcile();
      } catch (RuntimeException e) {
        log.warn("{}: could not compare with the exchange yet: {}", symbol, e.getMessage());
      }
      if (!taken(userId, symbol) && sync.readyForEntry(userId)) {
        log.info("{}: the sideways trial made room for another trade", symbol);
        return true;
      }
      if (i < TRIES - 1 && !waited()) {
        return false;
      }
    }
    log.warn("{}: the trial trade is not confirmed closed yet; no other trade starts", symbol);
    return false;
  }

  /** Whether a live trade of the account still holds the market. */
  private boolean taken(UUID userId, String symbol) {
    return trades.findLive().stream()
        .anyMatch(t -> t.userId().equals(userId) && t.symbol().equals(symbol));
  }

  /** Waits a moment; {@code false} when the app is stopping. */
  private boolean waited() {
    try {
      Thread.sleep(pause.toMillis());
      return true;
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return false;
    }
  }
}
