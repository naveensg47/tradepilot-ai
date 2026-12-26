package ai.tradepilot.signal.review;

import ai.tradepilot.analysis.judge.AiCallInfo;
import ai.tradepilot.analysis.review.ReviewNotes;
import ai.tradepilot.analysis.review.ReviewWriter;
import ai.tradepilot.common.exchange.ExchangeOwner;
import ai.tradepilot.signal.decision.DecisionRepository;
import ai.tradepilot.signal.decision.DecisionRepository.OutcomeCount;
import ai.tradepilot.signal.feedback.CallFeedback;
import ai.tradepilot.signal.feedback.CallFeedbackService;
import ai.tradepilot.signal.scorecard.Prediction;
import ai.tradepilot.signal.scorecard.ScoreLine;
import ai.tradepilot.signal.scorecard.ScorecardService;
import ai.tradepilot.signal.tradereview.TradeLessons;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Writes the nightly review (ADR-0043): gathers one day's calls and skip reasons, has the AI write
 * lessons and a summary (one call, inside the daily AI budget), falls back to plain code lessons
 * when the AI cannot, and stores the review with its morning report. The trader's thumbs up or down
 * on calls (ADR-0046) is part of the facts.
 */
@Service
public class DailyReviewService {

  private static final Logger log = LoggerFactory.getLogger(DailyReviewService.class);

  /** Days of calls loaded to find the reviewed day's calls (the scorecard counts back from now). */
  static final int LOOKBACK_DAYS = 3;

  private final ScorecardService scorecard;
  private final DecisionRepository decisions;
  private final ReviewWriter writer;
  private final DailyReviewRepository reviews;
  private final ReviewSettings settings;
  private final CallFeedbackService feedback;
  private final TraderTradeNotes tradeNotes;
  private final ReviewPatterns patterns;
  private final TradeLessons closedTrades;
  private final Clock clock;
  private final ExchangeOwner owner;

  /**
   * @param scorecard calls and their results (ADR-0036)
   * @param decisions stored decisions, for the skip reasons
   * @param writer the AI that writes the lessons
   * @param reviews stored reviews
   * @param settings time zone and switches
   * @param feedback the trader's feedback on calls (ADR-0046)
   * @param tradeNotes the trader's journal notes on trades (ADR-0056)
   * @param patterns what the "what if" report found over the last weeks (ADR-0058)
   * @param closedTrades the reviews of the day's closed trades (ADR-0135)
   * @param clock time source
   * @param owner whose private inputs the review may read (ADR-0071)
   */
  public DailyReviewService(
      ScorecardService scorecard,
      DecisionRepository decisions,
      ReviewWriter writer,
      DailyReviewRepository reviews,
      ReviewSettings settings,
      CallFeedbackService feedback,
      TraderTradeNotes tradeNotes,
      ReviewPatterns patterns,
      TradeLessons closedTrades,
      Clock clock,
      ExchangeOwner owner) {
    this.owner = owner;
    this.scorecard = scorecard;
    this.decisions = decisions;
    this.writer = writer;
    this.reviews = reviews;
    this.settings = settings;
    this.feedback = feedback;
    this.tradeNotes = tradeNotes;
    this.patterns = patterns;
    this.closedTrades = closedTrades;
    this.clock = clock;
  }

  /**
   * Yesterday in the trader's time zone.
   *
   * @return the day before today
   */
  public LocalDate yesterday() {
    return LocalDate.ofInstant(clock.instant(), settings.zone()).minusDays(1);
  }

  /**
   * Writes yesterday's review unless it exists.
   *
   * @return the review, new or already written
   */
  public DailyReview reviewYesterdayIfMissing() {
    LocalDate day = yesterday();
    Optional<DailyReview> done = reviews.find(day);
    if (done.isPresent()) {
      log.debug("Nightly review of {} already written", day);
      return done.get();
    }
    return review(day);
  }

  /**
   * Writes (or rewrites) the review of one day.
   *
   * @param day the day, in the trader's time zone
   * @return the stored review
   */
  public DailyReview review(LocalDate day) {
    ZoneId zone = settings.zone();
    Instant start = day.atStartOfDay(zone).toInstant();
    Instant end = day.plusDays(1).atStartOfDay(zone).toInstant();
    List<Prediction> calls =
        scorecard.lastDays(LOOKBACK_DAYS).predictions().stream()
            .filter(p -> !p.madeAt().isBefore(start) && p.madeAt().isBefore(end))
            .toList();
    List<OutcomeCount> skips = decisions.countOutcomes(start, end);
    List<String> earlier =
        reviews
            .latest()
            .filter(r -> r.reviewDate().isBefore(day))
            .map(DailyReview::lessons)
            .orElse(List.of());
    // The trader's own inputs (thumbs, journal notes, what-if findings) teach the review, but only
    // the exchange owner's: they steer the AI that trades the owner's key, and only the owner sees
    // the review (ADR-0071). With no owner configured the review uses calls and outcomes only.
    Optional<UUID> trader = owner.id();
    List<CallFeedback> traderNotes =
        trader.isPresent() ? feedback.forReview(start, clock.instant()) : List.of();
    List<String> journal =
        trader.map(u -> tradeNotes.linesBetween(u, start, clock.instant())).orElse(List.of());
    String facts =
        ReviewFacts.facts(day, zone, calls, skips, earlier, traderNotes)
            + ReviewFacts.journal(journal)
            + ReviewFacts.closedTrades(
                trader.map(u -> closedTrades.linesBetween(u, start, end)).orElse(List.of()))
            + ReviewFacts.patterns(trader.isPresent() ? patterns() : List.of());
    log.info(
        "Nightly review of {}: {} call(s), {} read outcome row(s), {} trader feedback,"
            + " {} journal note(s); asking the AI for lessons",
        day,
        calls.size(),
        skips.size(),
        traderNotes.size(),
        journal.size());
    ReviewNotes notes = writer.write(facts);
    boolean byAi = notes.written() && !notes.lessons().isEmpty();
    List<String> lessons =
        byAi ? notes.lessons() : ReviewFacts.codeLessons(calls, skips, traderNotes);
    if (!byAi) {
      log.warn(
          "Nightly review of {} written without the AI: {}",
          day,
          notes.unavailable() == null ? "no lessons in the answer" : notes.unavailable());
    }
    String summary = notes.written() ? notes.summary() : null;
    String report = ReviewFacts.report(day, calls, summary, lessons, byAi, notes.unavailable());
    ScoreLine all = ScoreLine.of("ALL", calls);
    AiCallInfo call = notes.call();
    DailyReview stored =
        reviews.save(
            new DailyReview(
                null,
                day,
                zone.getId(),
                start,
                end,
                all.calls(),
                all.wins(),
                all.losses(),
                all.netPoints(),
                summary,
                lessons,
                byAi,
                report,
                facts,
                call == null ? null : call.model(),
                call == null ? 0 : call.inputTokens(),
                call == null ? 0 : call.outputTokens(),
                clock.instant(),
                // IR-02: say whose private inputs taught it, so a later owner never uses it.
                trader.isPresent(),
                trader.orElse(null)));
    log.info("Morning report for {}:\n{}", day, report);
    return stored;
  }

  /**
   * A stored review.
   *
   * @param day the day, or {@code null} for the newest
   * @return the review, if written
   */
  public Optional<DailyReview> find(LocalDate day) {
    return day == null ? reviews.latest() : reviews.find(day);
  }

  /**
   * The newest review's lessons for the AI's reads, or an empty list when off or none yet.
   *
   * @return the lessons with the day they came from
   */
  public Optional<DailyReview> latestForReads() {
    if (!settings.enabled() || !settings.feedLessons()) {
      return Optional.empty();
    }
    try {
      return reviews.latest().filter(r -> !r.lessons().isEmpty());
    } catch (RuntimeException e) {
      log.warn("Latest review unavailable for the AI: {}", e.getMessage());
      return Optional.empty();
    }
  }

  /** The "what if" findings; a failure there must never stop the review. */
  private List<String> patterns() {
    try {
      return patterns.findingsForReview();
    } catch (RuntimeException e) {
      log.warn("What-if findings unavailable for the review: {}", e.getMessage());
      return List.of();
    }
  }
}
