package ai.tradepilot.signal.baseline;

import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.analysis.priceaction.PriceActionSetup;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.CandleRepository;
import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.DecisionOutcome;
import ai.tradepilot.signal.decision.DecisionRepository;
import ai.tradepilot.signal.decision.SignalTracking;
import ai.tradepilot.signal.decision.SkipReason;
import ai.tradepilot.signal.scorecard.CallResult;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Compares the AI with the code's own baseline on the same closes (R16, ADR-0087).
 *
 * <p>For each close the AI gave a valid verdict on, it puts the AI's stance (enter, wait, reject)
 * next to the setup the price action reader saw by itself (stored with the decision, ADR-0035). The
 * AI's entries are scored by their paper tracking; the reader's setups are replayed on the stored
 * candles of the same size ({@link BaselineReplay}). It also reports AI answer times and the prompt
 * versions in use. Read-only.
 */
@Service
public class BaselineComparisonService {

  private static final Logger log = LoggerFactory.getLogger(BaselineComparisonService.class);

  /** Longest period one report covers, in days. */
  public static final int MAX_DAYS = 30;

  /** Decisions of each outcome read per report; one more is asked to detect a cut. */
  static final int MAX_DECISIONS = 10_000;

  /** Candles a baseline setup is held at most. */
  public static final int HOLD_BARS = 24;

  /** How the baseline is scored, sent with every report. */
  static final String ASSUMPTIONS =
      "Code baseline: the price action reader's own setup at the same close, entered at the close"
          + " price with its stop and its target (or 2R when it saw a clear path), no fees, held at"
          + " most "
          + HOLD_BARS
          + " candles of the same size and scored at the last close if neither was hit; a candle"
          + " touching both counts the stop. AI: its own entries as the paper tracker scored them.";

  private final DecisionRepository decisions;
  private final CandleRepository candles;
  private final Clock clock;

  /**
   * @param decisions stored decisions
   * @param candles stored candles
   * @param clock time source
   */
  public BaselineComparisonService(
      DecisionRepository decisions, CandleRepository candles, Clock clock) {
    this.decisions = decisions;
    this.candles = candles;
    this.clock = clock;
  }

  /**
   * The comparison over the last few days.
   *
   * @param days 1 to {@link #MAX_DAYS}
   * @return the comparison
   * @throws IllegalArgumentException when days is out of range
   */
  public BaselineComparison lastDays(int days) {
    if (days < 1 || days > MAX_DAYS) {
      throw new IllegalArgumentException("days must be 1 to " + MAX_DAYS);
    }
    Instant to = clock.instant();
    Instant from = to.minus(Duration.ofDays(days));
    List<Decision> signals = decisions.findSince(DecisionOutcome.SIGNAL, from, MAX_DECISIONS + 1);
    List<Decision> skipped = decisions.findSince(DecisionOutcome.SKIPPED, from, MAX_DECISIONS + 1);
    boolean truncated = signals.size() > MAX_DECISIONS || skipped.size() > MAX_DECISIONS;
    List<Decision> all =
        new ArrayList<>(signals.subList(0, Math.min(signals.size(), MAX_DECISIONS)));
    all.addAll(skipped.subList(0, Math.min(skipped.size(), MAX_DECISIONS)));
    BaselineComparison report = compare(all, from, to, truncated);
    log.info(
        "AI vs code baseline over {} day(s): {} close(s) asked, AI {}R, code {}R",
        days,
        report.closesAsked(),
        report.ai().totalR(),
        report.code().totalR());
    return report;
  }

  /** Builds the report from the period's decisions. */
  BaselineComparison compare(List<Decision> all, Instant from, Instant to, boolean truncated) {
    Map<AiStance, Integer> stances = new EnumMap<>(AiStance.class);
    Map<String, Integer> prompts = new TreeMap<>();
    List<Long> latencies = new ArrayList<>();
    int unavailable = 0;
    int same = 0;
    int opposite = 0;
    int aiOnly = 0;
    int codeWaited = 0;
    int codeRejected = 0;
    int neither = 0;
    Tally ai = new Tally();
    Tally code = new Tally();
    Map<String, List<Candle>> candleCache = new HashMap<>();

    for (Decision d : all) {
      if (d.aiCall() != null && d.aiCall().latencyMillis() > 0) {
        latencies.add(d.aiCall().latencyMillis());
      }
      SetupJudgement j = d.judgement();
      if (j == null) {
        if (d.skipReason() == SkipReason.AI_UNAVAILABLE) {
          unavailable++;
        }
        continue;
      }
      AiStance stance = AiStance.of(j);
      stances.merge(stance, 1, Integer::sum);
      if (d.promptVersion() != null) {
        prompts.merge(d.promptVersion(), 1, Integer::sum);
      }
      PriceActionSetup setup = d.priceAction() == null ? null : d.priceAction().setup();

      if (stance == AiStance.ENTER) {
        ai.add(aiResult(d));
      }
      if (setup != null) {
        code.add(replay(d, setup, from, to, candleCache));
      }

      if (stance == AiStance.ENTER && setup != null) {
        if (j.direction() == setup.direction()) {
          same++;
        } else {
          opposite++;
        }
      } else if (stance == AiStance.ENTER) {
        aiOnly++;
      } else if (setup != null) {
        if (stance == AiStance.WAIT) {
          codeWaited++;
        } else {
          codeRejected++;
        }
      } else {
        neither++;
      }
    }
    int asked = stances.values().stream().mapToInt(Integer::intValue).sum();
    return new BaselineComparison(
        from,
        to,
        asked,
        stances,
        unavailable,
        new BaselineComparison.Agreement(same, opposite, aiOnly, codeWaited, codeRejected, neither),
        ai.score(),
        code.score(),
        latency(latencies),
        prompts,
        HOLD_BARS,
        truncated,
        ASSUMPTIONS);
  }

  /** The AI's entry result in R, or {@code null} while unscored. */
  private static Double aiResult(Decision d) {
    if (d.signal() == null || d.signal().tracking() == null) {
      return null;
    }
    SignalTracking t = d.signal().tracking();
    CallResult result = CallResult.of(t);
    if (!result.decided() && result != CallResult.FLAT) {
      return null;
    }
    return t.resultR() == null ? 0.0 : t.resultR().doubleValue();
  }

  /** The code setup's result in R, or {@code null} when it cannot be scored. */
  private Double replay(
      Decision d,
      PriceActionSetup setup,
      Instant periodFrom,
      Instant now,
      Map<String, List<Candle>> cache) {
    Timeframe tf = d.timeframe();
    Instant close = d.candleOpenTime().plus(tf.duration());
    Instant end = close.plus(tf.duration().multipliedBy(HOLD_BARS));
    if (end.isAfter(now)) {
      end = tf.floor(now);
    }
    List<Candle> after = new ArrayList<>();
    for (Candle c : range(d.symbol(), tf, periodFrom, now, cache)) {
      if (!c.openTime().isBefore(close) && !c.closeTime().isAfter(end)) {
        after.add(c);
      }
    }
    BaselineReplay.Result r =
        BaselineReplay.replay(
            setup.direction(), d.closePrice().doubleValue(), setup.stop(), setup.target(), after);
    boolean final_ = r.outcome() == BaselineOutcome.WIN || r.outcome() == BaselineOutcome.LOSS;
    boolean timedOutComplete =
        r.outcome() == BaselineOutcome.TIMED_OUT && after.size() >= HOLD_BARS;
    return final_ || timedOutComplete ? r.r() : null;
  }

  /**
   * Candles of one instrument and size over the whole report window, loaded once per report: a
   * close near the start needs the candles after it, which are all inside the window.
   */
  private List<Candle> range(
      String symbol, Timeframe tf, Instant from, Instant to, Map<String, List<Candle>> cache) {
    return cache.computeIfAbsent(
        symbol + "/" + tf.code(), k -> candles.findRange(symbol, tf, tf.floor(from), to));
  }

  /** Median, 90th percentile and max of the answer times. */
  static BaselineComparison.Latency latency(List<Long> millis) {
    if (millis.isEmpty()) {
      return new BaselineComparison.Latency(0, 0, 0, 0);
    }
    List<Long> sorted = new ArrayList<>(millis);
    sorted.sort(Long::compare);
    int n = sorted.size();
    long median = sorted.get((n - 1) / 2);
    long p90 = sorted.get((int) Math.ceil(0.9 * n) - 1);
    return new BaselineComparison.Latency(n, median, p90, sorted.get(n - 1));
  }

  /** Running totals of one side. */
  private static final class Tally {
    private int setups;
    private int scored;
    private int wins;
    private int losses;
    private double total;

    /** Adds one setup; {@code null} is a setup without a final result. */
    void add(Double r) {
      setups++;
      if (r == null) {
        return;
      }
      scored++;
      total += r;
      if (r > 0) {
        wins++;
      } else if (r < 0) {
        losses++;
      }
    }

    /** The totals. */
    BaselineComparison.Score score() {
      double avg = scored == 0 ? 0 : total / scored;
      return new BaselineComparison.Score(
          setups, scored, wins, losses, round(total), round(avg), setups - scored);
    }

    /** Two decimals. */
    private static double round(double v) {
      return Math.round(v * 100) / 100.0;
    }
  }
}
