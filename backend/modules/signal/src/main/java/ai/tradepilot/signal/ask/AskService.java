package ai.tradepilot.signal.ask;

import ai.tradepilot.analysis.ask.ChartAnswer;
import ai.tradepilot.analysis.ask.ChartAnswerer;
import ai.tradepilot.analysis.ask.ChartQuestionRequest;
import ai.tradepilot.analysis.judge.claude.AiBudgetStatus;
import ai.tradepilot.analysis.judge.claude.ClaudeChartAnswerer;
import ai.tradepilot.analysis.judge.claude.DailyAiBudget;
import ai.tradepilot.marketdata.MarketDataProperties;
import ai.tradepilot.signal.ask.AskRefusedException.Reason;
import ai.tradepilot.signal.ask.ChartQuestionRepository.Spent;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Answers the trader's questions about a chart (ADR-0125): checks the question and the day's money
 * for questions, gathers the facts, asks the AI and stores the exchange.
 *
 * <p>Two limits apply. Questions have a small daily allowance of their own ({@link
 * AskSettings#maxDollarsPerDay()}), worked out from the stored costs so a restart does not reset
 * it; and every call still has to fit in the daily AI cap shared with the market reads. One
 * question is answered at a time, so a double click never pays twice.
 */
@Service
public class AskService {

  /** Longest question. */
  public static final int MAX_QUESTION = 300;

  /** Conversation shown again when the page opens. */
  static final Duration SHOWN_FOR = Duration.ofHours(24);

  private static final int SHOWN = 10;
  private static final Logger log = LoggerFactory.getLogger(AskService.class);

  private final AskSettings settings;
  private final ChartFacts facts;
  private final ChartAnswerer answerer;
  private final ChartQuestionRepository questions;
  private final DailyAiBudget budget;
  private final MarketDataProperties markets;
  private final Clock clock;
  private final ReentrantLock asking = new ReentrantLock();

  /**
   * @param settings allowance and conversation length
   * @param facts writes what the AI needs to know
   * @param answerer the AI
   * @param questions stored questions
   * @param budget the daily AI cap shared with the market reads
   * @param markets the followed instruments
   * @param clock time source
   */
  public AskService(
      AskSettings settings,
      ChartFacts facts,
      ChartAnswerer answerer,
      ChartQuestionRepository questions,
      DailyAiBudget budget,
      MarketDataProperties markets,
      Clock clock) {
    this.settings = settings;
    this.facts = facts;
    this.answerer = answerer;
    this.questions = questions;
    this.budget = budget;
    this.markets = markets;
    this.clock = clock;
  }

  /** Whether the trader may ask at all. */
  public boolean enabled() {
    return settings.enabled();
  }

  /**
   * The conversation of the last day on one instrument.
   *
   * @param userId the trader
   * @param symbol instrument
   * @return answered questions, oldest first
   */
  public List<ChartQuestion> conversation(UUID userId, String symbol) {
    return questions
        .answered(userId, followed(symbol), clock.instant().minus(SHOWN_FOR), SHOWN)
        .reversed();
  }

  /**
   * About how many more questions fit today, in the questions' allowance and in the AI cap.
   *
   * @return the estimate, zero when none
   */
  public int questionsLeft() {
    Spent today = spentToday();
    AiBudgetStatus all = budget.status();
    BigDecimal left =
        settings
            .maxDollarsPerDay()
            .subtract(today.dollars())
            .min(all.limitDollars().subtract(all.spentDollars()));
    if (!settings.enabled() || left.signum() <= 0) {
      return 0;
    }
    BigDecimal each =
        today.questions() == 0 || today.dollars().signum() == 0
            ? settings.estimatedDollarsPerQuestion()
            : today.dollars().divide(BigDecimal.valueOf(today.questions()), MathContext.DECIMAL64);
    // The last question may pass the allowance by less than its own cost, so round up.
    return left.divide(each, 0, RoundingMode.UP).intValue();
  }

  /**
   * Answers one question.
   *
   * @param userId the trader
   * @param symbol a followed instrument
   * @param question what they ask, at most {@link #MAX_QUESTION} characters
   * @param zone their time zone, for times in the answer
   * @return the question with its answer
   * @throws IllegalArgumentException for an unknown instrument or an empty or too long question
   * @throws AskRefusedException when switched off, busy, over the allowance, or the AI cannot
   *     answer
   */
  public ChartQuestion ask(UUID userId, String symbol, String question, ZoneId zone) {
    String market = followed(symbol);
    String asked = clean(question);
    if (!settings.enabled()) {
      throw new AskRefusedException(Reason.OFF, "Ask the AI is switched off.");
    }
    if (!asking.tryLock()) {
      throw new AskRefusedException(
          Reason.BUSY, "The AI is still answering your last question. Try again in a moment.");
    }
    try {
      return answer(userId, market, asked, zone);
    } finally {
      asking.unlock();
    }
  }

  /** Checks the allowance, asks and stores; the caller holds the lock. */
  private ChartQuestion answer(UUID userId, String symbol, String question, ZoneId zone) {
    if (spentToday().dollars().compareTo(settings.maxDollarsPerDay()) >= 0) {
      log.info("Question on {} refused: today's allowance for questions is used up", symbol);
      throw new AskRefusedException(
          Reason.LIMIT,
          "Today's $%s for questions is used up, so the rest of the AI money stays with the"
                  .formatted(settings.maxDollarsPerDay().setScale(2, RoundingMode.HALF_UP))
              + " autopilot. It starts again at 00:00 UTC.");
    }
    Instant now = clock.instant();
    ChartFacts.Written written = facts.write(userId, symbol, now, zone);
    ChartAnswer answer =
        answerer.answer(
            new ChartQuestionRequest(written.text(), earlier(userId, symbol, now), question));
    ChartQuestion done = null;
    if (answer.billed()) {
      done =
          new ChartQuestion(
              null,
              userId,
              symbol,
              now,
              written.price(),
              question,
              answer.text(),
              answer.changesMind(),
              ClaudeChartAnswerer.PROMPT_VERSION,
              answer.call().model(),
              answer.call().inputTokens(),
              answer.call().outputTokens(),
              answer.costDollars());
      store(done);
    }
    if (!answer.answered() || done == null) {
      throw new AskRefusedException(
          Reason.UNAVAILABLE, "The AI could not answer: " + answer.unavailable() + ".");
    }
    log.info("Question on {} answered for ${}", symbol, answer.costDollars().toPlainString());
    return done;
  }

  /** Stores the exchange; the trader still gets a paid answer when storing fails. */
  private void store(ChartQuestion question) {
    try {
      questions.save(question);
    } catch (RuntimeException e) {
      log.error("Could not store a question on {}: {}", question.symbol(), e.getMessage(), e);
    }
  }

  /** The last few exchanges, oldest first, while they are recent. */
  private List<ChartQuestionRequest.Turn> earlier(UUID userId, String symbol, Instant now) {
    if (settings.followUps() == 0) {
      return List.of();
    }
    return questions
        .answered(userId, symbol, now.minus(settings.followUpFor()), settings.followUps())
        .reversed()
        .stream()
        .map(q -> new ChartQuestionRequest.Turn(q.question(), q.answer()))
        .toList();
  }

  /** What questions cost this UTC day. */
  private Spent spentToday() {
    return questions.spentSince(clock.instant().truncatedTo(ChronoUnit.DAYS));
  }

  /** Requires a followed instrument. */
  private String followed(String symbol) {
    String s = symbol == null ? "" : symbol.strip().toUpperCase(Locale.ROOT);
    if (!markets.symbols().contains(s)) {
      throw new IllegalArgumentException("You can ask about " + markets.symbols());
    }
    return s;
  }

  /** The question on one line; empty or too long is refused. */
  private static String clean(String question) {
    String q = question == null ? "" : question.replaceAll("\\s+", " ").strip();
    if (q.isEmpty()) {
      throw new IllegalArgumentException("Type a question first");
    }
    if (q.length() > MAX_QUESTION) {
      throw new IllegalArgumentException(
          "A question can be at most %d characters".formatted(MAX_QUESTION));
    }
    return q;
  }
}
