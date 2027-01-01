package ai.tradepilot.tracker;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.schedule.SlowJobs;
import ai.tradepilot.marketdata.CandleFeed;
import ai.tradepilot.marketdata.live.ConditionalOnLivePricesEnabled;
import ai.tradepilot.signal.decision.SignalTracking;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Scores the ideas from before ADR-0170 once more, from the market's 1-minute candles and with the
 * tracker's own rules, and corrects the results that were wrong. It works through the list the
 * migration made, a few at a time, and then has nothing left to do. The first result is kept.
 */
@Component
@ConditionalOnLivePricesEnabled
public class SignalRechecker {

  private static final Logger log = LoggerFactory.getLogger(SignalRechecker.class);

  /** Ideas scored per pass, so the candle downloads never crowd out live work. */
  static final int PER_PASS = 20;

  /** Candles are read this much at a time; most ideas end within the first part. */
  private static final Duration CHUNK = Duration.ofDays(1);

  /** Smaller differences in R come from the minute a time limit falls in. */
  private static final BigDecimal SAME_R = new BigDecimal("0.05");

  private final SignalTrackingRepository repository;
  private final CandleFeed candles;
  private final TrackerSettings settings;
  private final Clock clock;

  /**
   * @param repository tracking storage
   * @param candles the market's candles
   * @param settings entry window and time stop
   * @param clock time source
   */
  public SignalRechecker(
      SignalTrackingRepository repository,
      CandleFeed candles,
      TrackerSettings settings,
      Clock clock) {
    this.repository = repository;
    this.candles = candles;
    this.settings = settings;
    this.clock = clock;
  }

  /** Scores the next few ideas; a failure ends the pass and is tried again on the next one. */
  @Scheduled(scheduler = SlowJobs.SCHEDULER, initialDelayString = "PT1M", fixedDelayString = "PT1M")
  public void run() {
    try {
      int corrected = 0;
      List<Recheck> next = repository.findToRecheck(PER_PASS);
      for (Recheck idea : next) {
        if (recheck(idea)) {
          corrected++;
        }
      }
      if (!next.isEmpty()) {
        log.info("Scored {} older idea(s) again, corrected {}", next.size(), corrected);
      }
    } catch (RuntimeException e) {
      log.warn("Scoring older ideas again stopped; it goes on in a minute: {}", e.getMessage());
    }
  }

  /**
   * Scores one idea again.
   *
   * @return whether its result was corrected
   */
  private boolean recheck(Recheck idea) {
    long id = idea.fresh().decisionId();
    TrackedSignal signal = idea.fresh();
    List<SignalEvent> events = new ArrayList<>();
    Instant now = clock.instant();
    Instant from = Timeframe.M1.floor(signal.checkedUntil());
    boolean anyCandle = false;
    while (signal.tracking().status().isOpen() && from.isBefore(now)) {
      Instant to = from.plus(CHUNK).isBefore(now) ? from.plus(CHUNK) : now;
      for (Candle candle : candles.candles(signal.symbol(), Timeframe.M1, from, to)) {
        anyCandle = true;
        var progress = PaperTradeRules.onCandle(signal, candle, now, settings);
        signal = progress.signal();
        events.addAll(progress.events());
      }
      from = to;
    }
    if (!anyCandle) {
      log.warn("Signal {}: no candles to score it again, result left as recorded", id);
      repository.markRechecked(id, now);
      return false;
    }
    if (signal.tracking().status().isOpen()) {
      log.debug("Signal {}: not finished on the market yet, scored again later", id);
      return false;
    }
    if (sameResult(idea.stored(), signal.tracking())) {
      repository.markRechecked(id, now);
      return false;
    }
    repository.correct(new PaperTradeRules.Progress(signal, List.copyOf(events)), now);
    log.info(
        "Signal {} {}: result corrected from {} {} R to {} {} R",
        id,
        signal.symbol(),
        idea.stored().status(),
        idea.stored().resultR(),
        signal.tracking().status(),
        signal.tracking().resultR());
    return true;
  }

  /** Whether two results are the same ending, the same best target and nearly the same R. */
  private static boolean sameResult(SignalTracking a, SignalTracking b) {
    return a.status() == b.status()
        && a.bestTarget() == b.bestTarget()
        && a.resultR() != null
        && a.resultR().subtract(b.resultR()).abs().compareTo(SAME_R) <= 0;
  }
}
