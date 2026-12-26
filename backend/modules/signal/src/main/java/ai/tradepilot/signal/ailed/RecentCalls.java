package ai.tradepilot.signal.ailed;

import ai.tradepilot.signal.feedback.CallFeedbackService;
import ai.tradepilot.signal.review.DailyReview;
import ai.tradepilot.signal.review.DailyReviewService;
import ai.tradepilot.signal.scorecard.Prediction;
import ai.tradepilot.signal.scorecard.ScoreLine;
import ai.tradepilot.signal.scorecard.ScorecardService;
import ai.tradepilot.signal.tradereview.TradeLessons;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * The AI's own track record, written for its next read (ADR-0037, daily learning): how its recent
 * calls on one instrument went, by direction and by kind of setup, and the last few results. The AI
 * leans on what worked and is pickier where it lost, so its read improves day by day without any
 * fixed rule set. The trader's own thumbs up or down on recent reads (ADR-0046) is added too.
 */
@Component
public class RecentCalls {

  private static final Logger log = LoggerFactory.getLogger(RecentCalls.class);
  private static final DateTimeFormatter WHEN =
      DateTimeFormatter.ofPattern("MMM d HH:mm", Locale.ROOT).withZone(ZoneOffset.UTC);

  /** Days of calls looked back over. */
  static final int DAYS = 7;

  /** Last results listed one by one. */
  static final int LAST = 6;

  private final ScorecardService scorecard;
  private final ObjectProvider<DailyReviewService> reviews;
  private final ObjectProvider<CallFeedbackService> feedback;
  private final ObjectProvider<TradeLessons> closedTrades;

  /**
   * @param scorecard the calls and what happened to them (ADR-0036)
   * @param reviews the nightly review, whose lessons are added (ADR-0043); may be absent
   * @param feedback the trader's feedback on calls (ADR-0046); may be absent
   * @param closedTrades the lessons of closed trades (ADR-0135); may be absent
   */
  public RecentCalls(
      ScorecardService scorecard,
      ObjectProvider<DailyReviewService> reviews,
      ObjectProvider<CallFeedbackService> feedback,
      ObjectProvider<TradeLessons> closedTrades) {
    this.scorecard = scorecard;
    this.reviews = reviews;
    this.feedback = feedback;
    this.closedTrades = closedTrades;
  }

  /**
   * The track record of one instrument as plain lines, followed by the trader's feedback on recent
   * reads (ADR-0046), the lessons of its closed trades (ADR-0135) and the lessons of the latest
   * nightly review (ADR-0043), or an empty string when there is none of them yet. A failure to read
   * them is logged and treated as none, so a read never fails because of it.
   *
   * @param symbol instrument symbol
   * @return the lines
   */
  public String of(String symbol) {
    try {
      List<Prediction> calls =
          scorecard.lastDays(DAYS).predictions().stream()
              .filter(p -> p.symbol().equals(symbol))
              .toList();
      return describe(symbol, calls) + traderFeedback(symbol) + closedTrades(symbol) + lessons();
    } catch (RuntimeException e) {
      log.warn("Recent calls of {} unavailable for the AI: {}", symbol, e.getMessage());
      return traderFeedback(symbol) + closedTrades(symbol) + lessons();
    }
  }

  /** The trader's recent feedback on this instrument, or an empty string. */
  private String traderFeedback(String symbol) {
    CallFeedbackService service = feedback.getIfAvailable();
    return service == null ? "" : service.forRead(symbol);
  }

  /** What the instrument's own closed trades taught (ADR-0135), or an empty string. */
  private String closedTrades(String symbol) {
    TradeLessons lessons = closedTrades.getIfAvailable();
    return lessons == null ? "" : lessons.forRead(symbol);
  }

  /** The latest review's lessons as lines, or an empty string. */
  private String lessons() {
    DailyReviewService service = reviews.getIfAvailable();
    if (service == null) {
      return "";
    }
    return service.latestForReads().map(RecentCalls::lessonLines).orElse("");
  }

  /**
   * Writes a review's lessons (pure, for tests).
   *
   * @param review the review
   * @return the lines
   */
  static String lessonLines(DailyReview review) {
    StringBuilder text = new StringBuilder(256);
    text.append(
        f(
            "- lessons you wrote in your review of %s (all instruments):%n",
            review.reviewDate().toString()));
    review.lessons().forEach(l -> text.append("  - ").append(l).append('\n'));
    return text.toString();
  }

  /**
   * Writes the track record (pure, for tests).
   *
   * @param symbol instrument symbol
   * @param calls the instrument's calls, newest first
   * @return the lines, or an empty string without decided calls
   */
  static String describe(String symbol, List<Prediction> calls) {
    List<Prediction> decided = calls.stream().filter(p -> p.result().decided()).toList();
    if (decided.isEmpty()) {
      return "";
    }
    ScoreLine all = ScoreLine.of(symbol, decided);
    StringBuilder text = new StringBuilder(512);
    text.append(
        f(
            "- last %d days on %s: %d finished calls, %d won, %d lost%s, net %s points;"
                + " TP1 reached %d times, TP2 %d, TP3 %d%n",
            DAYS,
            symbol,
            decided.size(),
            all.wins(),
            all.losses(),
            all.winRatePct() == null ? "" : " (" + plain(all.winRatePct()) + "% win rate)",
            signed(all.netPoints()),
            all.tp1Hits(),
            all.tp2Hits(),
            all.tp3Hits()));
    text.append("- by direction: ").append(split(decided, Prediction::direction)).append('\n');
    text.append("- by setup: ").append(split(decided, Prediction::setupType)).append('\n');
    text.append("- latest results (newest first):\n");
    decided.stream()
        .limit(LAST)
        .forEach(p ->
            text.append(
                f(
                    "  - %s %s %s: %s, %s points%n",
                    WHEN.format(p.madeAt()),
                    p.direction(),
                    p.setupType(),
                    p.result().name().toLowerCase(Locale.ROOT),
                    p.points() == null ? "n/a" : signed(p.points()))));
    return text.toString();
  }

  /** Wins, losses and points per group, for example "LONG 4 won 1 lost +22". */
  private static String split(List<Prediction> calls, Function<Prediction, String> key) {
    Map<String, List<Prediction>> groups =
        calls.stream().collect(Collectors.groupingBy(key, TreeMap::new, Collectors.toList()));
    return groups.entrySet().stream()
        .map(e -> {
          ScoreLine line = ScoreLine.of(e.getKey(), e.getValue());
          return "%s %d won %d lost %s"
              .formatted(e.getKey(), line.wins(), line.losses(), signed(line.netPoints()));
        })
        .collect(Collectors.joining("; "));
  }

  /** A number with its sign. */
  private static String signed(BigDecimal value) {
    String text = plain(value.setScale(1, RoundingMode.HALF_UP));
    return value.signum() > 0 ? "+" + text : text;
  }

  /** A decimal without exponent notation or trailing zeros. */
  private static String plain(BigDecimal value) {
    return value.stripTrailingZeros().toPlainString();
  }

  /** Formats with a fixed locale. */
  private static String f(String pattern, Object... args) {
    return String.format(Locale.ROOT, pattern, args);
  }
}
