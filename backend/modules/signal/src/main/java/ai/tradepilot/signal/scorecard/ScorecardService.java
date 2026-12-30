package ai.tradepilot.signal.scorecard;

import ai.tradepilot.common.domain.TimeRange;
import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.DecisionOutcome;
import ai.tradepilot.signal.decision.DecisionRepository;
import ai.tradepilot.signal.decision.SignalTracking;
import ai.tradepilot.signal.decision.TradeSignal;
import ai.tradepilot.signal.levels.TradeLevels;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Builds the prediction scorecard from the stored signals and their tracking. Points are the
 * tracker's result in R times the plan's risk in points, so a call that banked half at TP1 and
 * closed the rest at break-even shows the points it really kept.
 */
@Service
public class ScorecardService {

  private static final Logger log = LoggerFactory.getLogger(ScorecardService.class);

  /**
   * Most calls read for one scorecard: far above 90 days of signals (at most 96 closes a day per
   * instrument), so it only guards memory. Going over it is reported, never hidden (R09).
   */
  static final int MAX_CALLS = 5_000;

  /** Label of the line that adds up every instrument. */
  public static final String ALL = "ALL";

  private final DecisionRepository decisions;
  private final Clock clock;

  /**
   * @param decisions stored decisions
   * @param clock time source
   */
  public ScorecardService(DecisionRepository decisions, Clock clock) {
    this.decisions = decisions;
    this.clock = clock;
  }

  /**
   * The scorecard of the last days.
   *
   * @param days how many days back, 1 to 90
   * @return the scorecard
   * @throws IllegalArgumentException for days outside 1 to 90
   */
  public Scorecard lastDays(int days) {
    if (days < 1 || days > 90) {
      throw new IllegalArgumentException("days must be between 1 and 90");
    }
    Instant since = clock.instant().minus(Duration.ofDays(days));
    return card(
        since, decisions.findSince(DecisionOutcome.SIGNAL, since, MAX_CALLS + 1), days + "d");
  }

  /**
   * The scorecard of the calls made inside a range, for example one calendar day (ADR-0117).
   *
   * @param range when the call was made; needs a start
   * @return the scorecard
   * @throws IllegalArgumentException for a range without a start
   */
  public Scorecard between(TimeRange range) {
    if (range.from() == null) {
      throw new IllegalArgumentException("from is required");
    }
    return card(
        range.from(),
        decisions.findRecent(null, DecisionOutcome.SIGNAL, range, MAX_CALLS + 1),
        range.from() + " to " + (range.to() == null ? "now" : range.to()));
  }

  /** Adds up the calls of one period; {@code label} names the period in the log. */
  private static Scorecard card(Instant since, List<Decision> found, String label) {
    boolean truncated = found.size() > MAX_CALLS;
    if (truncated) {
      log.warn(
          "Scorecard {}: more than {} calls since {}; the oldest are left out and totals are"
              + " partial",
          label,
          MAX_CALLS,
          since);
    }
    List<Prediction> calls =
        found.stream()
            .limit(MAX_CALLS)
            .filter(d -> d.signal() != null && d.id() != null)
            // A fixed rule's trade is not one of the AI's calls (ADR-0130), nor is an adopted
            // strategy's: the AI only agreed to it (ADR-0136).
            .filter(d -> !d.signal().setupType().byFixedRule() && d.signal().strategy() == null)
            .map(ScorecardService::prediction)
            .toList();
    Map<String, List<Prediction>> bySymbol = new TreeMap<>();
    for (Prediction p : calls) {
      bySymbol.computeIfAbsent(p.symbol(), s -> new ArrayList<>()).add(p);
    }
    List<ScoreLine> lines = new ArrayList<>();
    lines.add(ScoreLine.of(ALL, calls));
    bySymbol.forEach((symbol, list) -> lines.add(ScoreLine.of(symbol, list)));
    ScoreLine all = lines.getFirst();
    log.info(
        "Scorecard {}: {} call(s), {} win(s), {} loss(es), net {} points",
        label,
        all.calls(),
        all.wins(),
        all.losses(),
        all.netPoints().toPlainString());
    return new Scorecard(
        since, lines, calls, truncated, PaperAssumptions.VERSION, PaperAssumptions.RULES, 0);
  }

  /**
   * One call from a stored signal decision.
   *
   * @param d a decision with a signal
   * @return the call
   */
  static Prediction prediction(Decision d) {
    TradeSignal s = d.signal();
    TradeLevels l = s.levels();
    SignalTracking t = s.tracking();
    BigDecimal risk = l.riskPerUnit();
    return new Prediction(
        d.id(),
        d.symbol(),
        d.decidedAt(),
        s.direction().name(),
        s.setupType().name(),
        s.conviction(),
        l.entry(),
        l.stop(),
        l.target1(),
        l.target2(),
        l.target3(),
        l.target1().subtract(l.entry()).abs(),
        risk,
        CallResult.of(t),
        t.bestTarget(),
        inPoints(t.resultR(), risk),
        inPoints(t.maxFavourableR(), risk),
        t.closedAt());
  }

  /** An R value in points, two decimals; {@code null} stays {@code null}. */
  private static BigDecimal inPoints(BigDecimal r, BigDecimal risk) {
    return r == null || risk == null ? null : r.multiply(risk).setScale(2, RoundingMode.HALF_UP);
  }
}
