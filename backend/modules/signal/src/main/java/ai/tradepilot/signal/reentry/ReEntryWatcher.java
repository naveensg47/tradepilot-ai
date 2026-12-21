package ai.tradepilot.signal.reentry;

import ai.tradepilot.analysis.judge.ReadyTrade;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.CandleClosedEvent;
import ai.tradepilot.marketdata.CandleRepository;
import ai.tradepilot.signal.ailed.AiLedSettings;
import ai.tradepilot.signal.ailed.ArmedTrade;
import ai.tradepilot.signal.ailed.ReadyTradeFirer;
import ai.tradepilot.signal.ailed.ReadyTradeRepository;
import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.DecisionRepository;
import ai.tradepilot.signal.decision.TradeSignal;
import ai.tradepilot.signal.levels.TradeLevels;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * Gives a trade stopped out by a quick wick one more chance (ADR-0060). At each close of the AI's
 * entry-chart candle it looks at the instrument's recent stop-outs; when {@link ReEntryRule} sees
 * the price close straight back past the stop, it stores the re-entry (once per stopped trade) and
 * fires it through {@link ReadyTradeFirer}, so the same price checks, sizing and discipline layer
 * decide whether it trades.
 */
@Component
public class ReEntryWatcher {

  private static final Logger log = LoggerFactory.getLogger(ReEntryWatcher.class);

  /** Candles averaged for the range the rule measures in. */
  private static final int RANGE_BARS = 14;

  private final ReEntrySettings settings;
  private final AiLedSettings aiLed;
  private final StopOuts stopOuts;
  private final DecisionRepository decisions;
  private final CandleRepository candles;
  private final ReadyTradeRepository readyTrades;
  private final ReadyTradeFirer firer;

  /**
   * @param settings re-entry limits
   * @param aiLed the AI's instruments and entry chart size
   * @param stopOuts recent stop-outs
   * @param decisions decision store, for the original targets
   * @param candles stored candles
   * @param readyTrades stored ready trades, where the re-entry is recorded
   * @param firer turns the re-entry into a decision
   */
  public ReEntryWatcher(
      ReEntrySettings settings,
      AiLedSettings aiLed,
      StopOuts stopOuts,
      DecisionRepository decisions,
      CandleRepository candles,
      ReadyTradeRepository readyTrades,
      ReadyTradeFirer firer) {
    this.settings = settings;
    this.aiLed = aiLed;
    this.stopOuts = stopOuts;
    this.decisions = decisions;
    this.candles = candles;
    this.readyTrades = readyTrades;
    this.firer = firer;
  }

  /**
   * Checks the instrument's recent stop-outs when an entry-chart candle closes.
   *
   * @param event the closed candle
   */
  @Async
  @EventListener
  public void onCandleClosed(CandleClosedEvent event) {
    Candle closed = event.candle();
    if (!settings.enabled()
        || closed.timeframe() != aiLed.base()
        || !aiLed.covers(closed.symbol())) {
      return;
    }
    if (event.late()) {
      // An old close could fire a re-entry at a price the market has left (R08, ADR-0081).
      log.info(
          "Re-entry check for {} skipped: close seen {} s late",
          closed.symbol(),
          event.lag().toSeconds());
      return;
    }
    try {
      check(closed, event.detectedAt());
    } catch (RuntimeException e) {
      log.warn("Re-entry check for {} failed: {}", closed.symbol(), e.getMessage(), e);
    }
  }

  /**
   * Checks one instrument after a candle closed.
   *
   * @param closed the closed candle
   * @param now when it was seen
   */
  void check(Candle closed, Instant now) {
    String symbol = closed.symbol();
    Timeframe tf = closed.timeframe();
    List<StopOut> outs = stopOuts.since(symbol, now.minus(settings.window()));
    if (outs.isEmpty()) {
      return;
    }
    Instant end = closed.openTime().plus(tf.duration());
    double atr = ReEntryRule.averageRange(candles.findLatest(symbol, tf, end, RANGE_BARS));
    for (StopOut out : outs) {
      Optional<ReEntryRule.Original> original = original(out);
      if (original.isEmpty()) {
        continue;
      }
      List<Candle> since = candles.findRange(symbol, tf, tf.floor(out.closedAt()), end);
      Optional<ReadyTrade> idea = ReEntryRule.check(out, original.get(), since, atr, settings);
      if (idea.isEmpty()) {
        log.debug("Trade #{} {}: no re-entry yet", out.tradeId(), symbol);
        continue;
      }
      fire(out, idea.get(), atr, now);
    }
  }

  /** The stopped trade's targets and setup, from its decision. */
  private Optional<ReEntryRule.Original> original(StopOut out) {
    Optional<Decision> decision = decisions.findById(out.decisionId());
    if (decision.isEmpty() || decision.get().signal() == null) {
      return Optional.empty();
    }
    TradeSignal s = decision.get().signal();
    TradeLevels l = s.levels();
    return Optional.of(
        new ReEntryRule.Original(
            s.direction(),
            s.setupType(),
            s.conviction(),
            l.target1().doubleValue(),
            l.target2() == null ? 0 : l.target2().doubleValue(),
            l.target3() == null ? 0 : l.target3().doubleValue(),
            s.horizon() == null ? null : s.horizon().style()));
  }

  /** Stores the re-entry once and fires it. */
  private void fire(StopOut out, ReadyTrade idea, double atr, Instant now) {
    ArmedTrade armed =
        new ArmedTrade(
            null,
            out.symbol(),
            out.decisionId(),
            idea,
            idea.conviction(),
            atr,
            idea.trigger(),
            now,
            now.plus(Duration.ofMinutes(idea.validMinutes())));
    Optional<ArmedTrade> saved = readyTrades.saveReEntry(armed, out.tradeId(), idea.reason(), now);
    if (saved.isEmpty()) {
      log.info("Trade #{} already had its re-entry", out.tradeId());
      return;
    }
    log.info(
        "RE-ENTRY #{} for stopped trade #{} {} {}: entry {} stop {} TP1 {} ({})",
        saved.get().id(),
        out.tradeId(),
        out.symbol(),
        idea.direction(),
        idea.trigger(),
        idea.stop(),
        idea.target1(),
        idea.reason());
    firer.fireAsync(saved.get(), idea.trigger());
  }
}
