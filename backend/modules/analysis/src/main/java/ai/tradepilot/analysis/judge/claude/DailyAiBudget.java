package ai.tradepilot.analysis.judge.claude;

import ai.tradepilot.analysis.judge.AiCallInfo;
import ai.tradepilot.analysis.judge.AiSpendHistory;
import ai.tradepilot.analysis.judge.AiSpendHistory.AiUsage;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Cost guard for Claude (ADR-0025): a daily cap in US dollars, plus a call cap against runaway
 * loops. Costs come from the tokens Claude reports on each answer, priced with the configured
 * per-million-token rates, so the cap tracks the real bill rather than a call count.
 *
 * <p>Before a call it reserves the expected cost (today's average, or the configured estimate) and
 * refuses when that would pass the cap; after the answer it replaces the reservation with the real
 * cost. At the first call of each UTC day, and after a restart, it reads what was already spent
 * today from {@link AiSpendHistory}, so restarting the app never resets the cap.
 */
@Component
public class DailyAiBudget {

  private static final Logger log = LoggerFactory.getLogger(DailyAiBudget.class);
  private static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000);

  private final ClaudeSettings settings;
  private final AiSpendHistory history;
  private final Clock clock;
  private LocalDate day;
  private BigDecimal spent = BigDecimal.ZERO;
  private BigDecimal reserved = BigDecimal.ZERO;
  private long calls;

  /**
   * @param settings caps and prices
   * @param history recorded usage; absent in modules that store no decisions
   * @param clock time source (UTC days)
   */
  @Autowired
  public DailyAiBudget(
      ClaudeSettings settings, ObjectProvider<AiSpendHistory> history, Clock clock) {
    this(settings, history.getIfAvailable(() -> since -> AiUsage.NONE), clock);
  }

  /**
   * Test constructor.
   *
   * @param settings caps and prices
   * @param history recorded usage
   * @param clock time source
   */
  DailyAiBudget(ClaudeSettings settings, AiSpendHistory history, Clock clock) {
    this.settings = settings;
    this.history = history;
    this.clock = clock;
  }

  /**
   * Reserves one call.
   *
   * @return empty when the call may go ahead; otherwise why not, in words for the decision log
   */
  public synchronized Optional<String> tryReserve() {
    rollOver();
    if (calls >= settings.maxCallsPerDay()) {
      return Optional.of("Daily limit of %d AI calls reached".formatted(settings.maxCallsPerDay()));
    }
    BigDecimal expected = costPerCall();
    if (spent.add(reserved).add(expected).compareTo(settings.maxDollarsPerDay()) > 0) {
      return Optional.of(
          "Daily AI budget of $%s used up ($%s spent)"
              .formatted(
                  settings.maxDollarsPerDay().toPlainString(),
                  spent.setScale(2, RoundingMode.HALF_UP).toPlainString()));
    }
    reserved = reserved.add(expected);
    return Optional.empty();
  }

  /**
   * Replaces a reservation with the real cost of the call.
   *
   * @param call the call's model and tokens; zero tokens when it failed before billing
   */
  public synchronized void settle(AiCallInfo call) {
    rollOver();
    reserved = reserved.subtract(costPerCall()).max(BigDecimal.ZERO);
    if (call == null || call.inputTokens() + call.outputTokens() == 0) {
      return;
    }
    BigDecimal cost = cost(call.inputTokens(), call.outputTokens());
    spent = spent.add(cost);
    calls++;
    log.info(
        "AI call cost ${}; today ${} of ${} over {} call(s)",
        cost.setScale(4, RoundingMode.HALF_UP).toPlainString(),
        spent.setScale(2, RoundingMode.HALF_UP).toPlainString(),
        settings.maxDollarsPerDay().toPlainString(),
        calls);
  }

  /**
   * Returns today's spending.
   *
   * @return the status
   */
  public synchronized AiBudgetStatus status() {
    rollOver();
    return new AiBudgetStatus(
        settings.maxDollarsPerDay(),
        spent.setScale(2, RoundingMode.HALF_UP),
        calls,
        costPerCall().setScale(4, RoundingMode.HALF_UP));
  }

  /** Expected cost of the next call: today's average, or the configured estimate. */
  private BigDecimal costPerCall() {
    return calls == 0
        ? settings.estimatedDollarsPerCall()
        : spent.divide(BigDecimal.valueOf(calls), MathContext.DECIMAL64);
  }

  /** Dollar cost of a call from its tokens. */
  private BigDecimal cost(long input, long output) {
    return BigDecimal.valueOf(input)
        .multiply(settings.inputDollarsPerMillion())
        .add(BigDecimal.valueOf(output).multiply(settings.outputDollarsPerMillion()))
        .divide(MILLION, MathContext.DECIMAL64);
  }

  /** Starts a new UTC day, loading what was already spent today. */
  private void rollOver() {
    LocalDate today = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
    if (today.equals(day)) {
      return;
    }
    day = today;
    AiUsage used = history.usedSince(today.atStartOfDay(ZoneOffset.UTC).toInstant());
    spent = cost(used.inputTokens(), used.outputTokens());
    calls = used.calls();
    reserved = BigDecimal.ZERO;
    log.info(
        "AI budget for {}: ${} already spent over {} call(s), cap ${}",
        today,
        spent.setScale(2, RoundingMode.HALF_UP).toPlainString(),
        calls,
        settings.maxDollarsPerDay().toPlainString());
  }
}
