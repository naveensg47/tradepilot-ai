package ai.tradepilot.signal.tradereview;

import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.exchange.ExchangeOwner;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Hands the lessons of closed trades to the AI (ADR-0135): the latest few and what keeps repeating
 * to every market read, and one day's reviews to the nightly review. Only the exchange owner's
 * trades are used, because they steer the AI that trades the owner's key (ADR-0071). Lessons inform
 * the AI; no code blocks a trade because of them.
 */
@Component
public class TradeLessons {

  private static final Logger log = LoggerFactory.getLogger(TradeLessons.class);
  private static final DateTimeFormatter WHEN =
      DateTimeFormatter.ofPattern("MMM d HH:mm", Locale.ENGLISH).withZone(ZoneOffset.UTC);

  /** Days of trades looked back over for what repeats. */
  public static final int DAYS = 30;

  /** Newest lessons shown one by one. */
  static final int LAST = 4;

  private final TradeReviewRepository reviews;
  private final TradeReviewSettings settings;
  private final ExchangeOwner owner;
  private final Clock clock;

  /**
   * @param reviews stored reviews
   * @param settings whether lessons are shown to the AI
   * @param owner whose trades count
   * @param clock time source
   */
  public TradeLessons(
      TradeReviewRepository reviews,
      TradeReviewSettings settings,
      ExchangeOwner owner,
      Clock clock) {
    this.reviews = reviews;
    this.settings = settings;
    this.owner = owner;
    this.clock = clock;
  }

  /**
   * The lessons of one market for the AI's next read. A failure is logged and treated as none.
   *
   * @param symbol instrument
   * @return lines, or an empty string
   */
  public String forRead(String symbol) {
    if (!settings.feedLessons() || owner.id().isEmpty()) {
      return "";
    }
    try {
      List<TradeReview> own =
          reviews.findSince(owner.id().get(), clock.instant().minus(Duration.ofDays(DAYS))).stream()
              .filter(r -> r.trade().symbol().equals(symbol))
              // A multi-day breakout is a fixed rule (ADR-0130): the AI did not choose it.
              .filter(r -> !byFixedRule(r.trade()))
              .toList();
      return describe(symbol, own, settings.followFor().toHours());
    } catch (RuntimeException e) {
      log.warn("Lessons of closed {} trades unavailable for the AI: {}", symbol, e.getMessage());
      return "";
    }
  }

  /**
   * The reviews of trades closed in a period, for the nightly review.
   *
   * @param userId whose trades
   * @param from inclusive start
   * @param to exclusive end
   * @return one line per trade the AI reviewed, newest first
   */
  public List<String> linesBetween(UUID userId, Instant from, Instant to) {
    try {
      return reviews.findSince(userId, from).stream()
          .filter(r -> r.byAi() && r.trade().closedAt().isBefore(to))
          .map(r -> r.trade().symbol() + " " + line(r))
          .toList();
    } catch (RuntimeException e) {
      log.warn("Trade reviews unavailable for the nightly review: {}", e.getMessage());
      return List.of();
    }
  }

  /** Writes the lines (pure, for tests). */
  static String describe(String symbol, List<TradeReview> reviews, long followHours) {
    StringBuilder text = new StringBuilder(1024);
    List<TradeReview> written = reviews.stream().filter(TradeReview::byAi).limit(LAST).toList();
    if (!written.isEmpty()) {
      text.append("- what you learned from your last closed trades on ").append(symbol);
      text.append(
          " (one trade proves little: use a lesson to check the same situation better, never as the"
              + " only reason to take or skip a trade):\n");
      written.forEach(r -> text.append("  - ").append(line(r)).append('\n'));
    }
    List<String> patterns = TradePatterns.of(reviews, followHours);
    if (!patterns.isEmpty()) {
      text.append(
          "- what keeps repeating in your closed trades on %s over the last %d days (weighs more than"
                  .formatted(symbol, DAYS)
              + " a single lesson; adjust the stop, target or entry for it):\n");
      patterns.forEach(p -> text.append("  - ").append(p).append('\n'));
    }
    return text.toString();
  }

  /** One trade: when, side, setup, result, cause, lesson and what came after. */
  private static String line(TradeReview r) {
    ClosedTrade t = r.trade();
    String after = afterText(r);
    return "%s %s%s, %s points, $%s after fees, %s. Lesson: %s%s"
        .formatted(
            WHEN.format(t.closedAt()),
            t.direction(),
            t.setupType() == null ? "" : " " + t.setupType(),
            signed(t.points()),
            t.pnl().setScale(2, RoundingMode.HALF_UP).toPlainString(),
            r.cause().text(),
            r.lesson(),
            after == null ? "" : " After the exit: " + after);
  }

  /**
   * What the price did after the exit, in one plain sentence.
   *
   * @param r the review
   * @return the sentence, or {@code null} until it was followed
   */
  public static String afterText(TradeReview r) {
    PricePath.After a = r.after();
    if (a == null) {
      return null;
    }
    if (a.target1() && !r.trade().target1Hit()) {
      return "the price reached target 1 after all, after going %s points further against the trade."
          .formatted(points(a.worst()));
    }
    return "the price went up to %s points further the trade's way and %s points the other way."
        .formatted(points(a.best()), points(a.worst()));
  }

  /** Whether code, not the AI, chose the trade. */
  private static boolean byFixedRule(ClosedTrade t) {
    return t.setupType() != null && SetupType.valueOf(t.setupType()).byFixedRule();
  }

  /** Points with a sign. */
  private static String signed(BigDecimal value) {
    return (value.signum() > 0 ? "+" : "") + points(value);
  }

  /** Points with at most one decimal. */
  static String points(BigDecimal value) {
    BigDecimal rounded = value.setScale(1, RoundingMode.HALF_UP);
    return rounded.signum() == 0 ? "0" : rounded.stripTrailingZeros().toPlainString();
  }
}
