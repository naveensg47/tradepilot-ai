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
 * per-million-token rates of the model that answered, so the cap tracks the real bill rather than a
 * call count.
 *
 * <p>Before a call it reserves the expected cost (today's average, or the configured estimate) and
 * refuses when that would pass the cap; after the answer it replaces the reservation with the real
 * cost. At the first call of each UTC day, and after a restart, it reads what was already spent
 * today from {@link AiSpendHistory}, so restarting the app never resets the cap.
 *
 * <p>The stronger model for key moments (ADR-0045) is priced at its own rates and may use at most
 * its share of the cap ({@link StrongModelSettings#maxShare()}), so routine reads keep the rest.
 *
 * <p>Tests on past markets (ADR-0137) count towards the same cap. Their cost is read from {@link
 * AiSpendHistory} each time, because it is stored before a group of questions is sent.
 */
@Component
public class DailyAiBudget {

  private static final Logger log = LoggerFactory.getLogger(DailyAiBudget.class);
  private static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000);

  /** How many calls the configured estimate counts as in the expected cost of a read. */
  private static final int ESTIMATE_WEIGHT = 10;

  private final ClaudeSettings settings;
  private final StrongModelSettings strong;
  private final AiSpendHistory history;
  private final Clock clock;
  private LocalDate day;
  private BigDecimal spent = BigDecimal.ZERO;
  private BigDecimal reserved = BigDecimal.ZERO;
  private long calls;
  private BigDecimal strongSpent = BigDecimal.ZERO;
  private BigDecimal strongReserved = BigDecimal.ZERO;
  private long strongCalls;
  private BigDecimal pastTests = BigDecimal.ZERO;

  /**
   * @param settings caps and prices
   * @param strong the stronger model's prices and share; absent means off
   * @param history recorded usage; absent in modules that store no decisions
   * @param clock time source (UTC days)
   */
  @Autowired
  public DailyAiBudget(
      ClaudeSettings settings,
      ObjectProvider<StrongModelSettings> strong,
      ObjectProvider<AiSpendHistory> history,
      Clock clock) {
    this(
        settings,
        strong.getIfAvailable(StrongModelSettings::off),
        history.getIfAvailable(() -> since -> AiUsage.NONE),
        clock);
  }

  /**
   * Test constructor without the stronger model.
   *
   * @param settings caps and prices
   * @param history recorded usage
   * @param clock time source
   */
  DailyAiBudget(ClaudeSettings settings, AiSpendHistory history, Clock clock) {
    this(settings, StrongModelSettings.off(), history, clock);
  }

  /**
   * Test constructor.
   *
   * @param settings caps and prices
   * @param strong the stronger model's prices and share
   * @param history recorded usage
   * @param clock time source
   */
  DailyAiBudget(
      ClaudeSettings settings, StrongModelSettings strong, AiSpendHistory history, Clock clock) {
    this.settings = settings;
    this.strong = strong;
    this.history = history;
    this.clock = clock;
  }

  /**
   * Reserves one call on the usual model.
   *
   * @return empty when the call may go ahead; otherwise why not, in words for the decision log
   */
  public synchronized Optional<String> tryReserve() {
    rollOver();
    Optional<String> refused = refusal(normalCostPerCall());
    if (refused.isEmpty()) {
      reserved = reserved.add(normalCostPerCall());
    }
    return refused;
  }

  /**
   * Reserves one call on the stronger model (ADR-0045), when it is on and both the daily cap and
   * its share leave room.
   *
   * @return {@code true} when reserved; {@code false} means use the usual model instead
   */
  public synchronized boolean tryReserveStrong() {
    if (!strong.enabled()) {
      return false;
    }
    rollOver();
    BigDecimal expected = strongCostPerCall();
    if (refusal(expected).isPresent()) {
      return false;
    }
    BigDecimal share = settings.maxDollarsPerDay().multiply(strong.maxShare());
    if (strongSpent.add(strongReserved).add(expected).compareTo(share) > 0) {
      log.info(
          "Stronger model's share of the AI budget (${}) used up; using {}",
          share.setScale(2, RoundingMode.HALF_UP).toPlainString(),
          settings.model());
      return false;
    }
    strongReserved = strongReserved.add(expected);
    return true;
  }

  /**
   * Replaces a usual-model reservation with the real cost of the call.
   *
   * @param call the call's model and tokens; zero tokens when it failed before billing
   */
  public void settle(AiCallInfo call) {
    settle(call, false);
  }

  /**
   * Replaces a reservation with the real cost of the call, priced by the model that answered.
   *
   * @param call the call's model and tokens; zero tokens when it failed before billing
   * @param strongReservation {@code true} when the reservation was made by {@link
   *     #tryReserveStrong()}
   */
  public synchronized void settle(AiCallInfo call, boolean strongReservation) {
    rollOver();
    if (strongReservation) {
      strongReserved = strongReserved.subtract(strongCostPerCall()).max(BigDecimal.ZERO);
    } else {
      reserved = reserved.subtract(normalCostPerCall()).max(BigDecimal.ZERO);
    }
    if (call == null || call.inputTokens() + call.outputTokens() == 0) {
      return;
    }
    boolean byStrong = strong.isStrong(call.model());
    BigDecimal cost = cost(call.inputTokens(), call.outputTokens(), byStrong);
    spent = spent.add(cost);
    calls++;
    if (byStrong) {
      strongSpent = strongSpent.add(cost);
      strongCalls++;
    }
    log.info(
        "AI call cost ${} ({}); today ${} of ${} over {} call(s)",
        cost.setScale(4, RoundingMode.HALF_UP).toPlainString(),
        call.model(),
        spent.setScale(2, RoundingMode.HALF_UP).toPlainString(),
        settings.maxDollarsPerDay().toPlainString(),
        calls);
  }

  /**
   * What a call cost, priced by the model that answered, for callers that store it.
   *
   * @param call the call's model and tokens
   * @return dollars; zero for no call
   */
  public BigDecimal priceOf(AiCallInfo call) {
    return call == null
        ? BigDecimal.ZERO
        : cost(call.inputTokens(), call.outputTokens(), strong.isStrong(call.model()));
  }

  /**
   * Returns today's spending.
   *
   * @return the status
   */
  public synchronized AiBudgetStatus status() {
    rollOver();
    BigDecimal average =
        calls == 0
            ? settings.estimatedDollarsPerCall()
            : spent.divide(BigDecimal.valueOf(calls), MathContext.DECIMAL64);
    return new AiBudgetStatus(
        settings.maxDollarsPerDay(),
        spent.add(pastTestsToday()).setScale(2, RoundingMode.HALF_UP),
        calls,
        average.setScale(4, RoundingMode.HALF_UP),
        steadyReadCost().setScale(4, RoundingMode.HALF_UP));
  }

  /**
   * Expected cost of an ordinary read: the usual model's average today, blended with the configured
   * estimate as if {@value #ESTIMATE_WEIGHT} calls had cost that, so one dear first call (it writes
   * the prompt cache) does not slow the whole day down (ADR-0128).
   */
  private BigDecimal steadyReadCost() {
    BigDecimal weight = BigDecimal.valueOf(ESTIMATE_WEIGHT);
    return settings
        .estimatedDollarsPerCall()
        .multiply(weight)
        .add(spent.subtract(strongSpent))
        .divide(weight.add(BigDecimal.valueOf(calls - strongCalls)), MathContext.DECIMAL64);
  }

  /** Why a call of the given expected cost may not go ahead, if it may not. */
  private Optional<String> refusal(BigDecimal expected) {
    if (calls >= settings.maxCallsPerDay()) {
      return Optional.of("Daily limit of %d AI calls reached".formatted(settings.maxCallsPerDay()));
    }
    BigDecimal used = spent.add(pastTestsToday());
    if (used.add(reserved).add(strongReserved).add(expected).compareTo(settings.maxDollarsPerDay())
        > 0) {
      return Optional.of(
          "Daily AI budget of $%s used up ($%s spent)"
              .formatted(
                  settings.maxDollarsPerDay().toPlainString(),
                  used.setScale(2, RoundingMode.HALF_UP).toPlainString()));
    }
    return Optional.empty();
  }

  /**
   * What tests on past markets cost today. When the store does not answer, the last known amount is
   * used, so a hiccup there never stops a live read.
   */
  private BigDecimal pastTestsToday() {
    try {
      pastTests = history.pastTestDollarsSince(day.atStartOfDay(ZoneOffset.UTC).toInstant());
    } catch (RuntimeException e) {
      log.warn("Cost of tests on past markets unknown, using ${}: {}", pastTests, e.getMessage());
    }
    return pastTests;
  }

  /** Expected cost of the next usual call: today's usual average, or the configured estimate. */
  private BigDecimal normalCostPerCall() {
    long normalCalls = calls - strongCalls;
    return normalCalls <= 0
        ? settings.estimatedDollarsPerCall()
        : spent
            .subtract(strongSpent)
            .divide(BigDecimal.valueOf(normalCalls), MathContext.DECIMAL64);
  }

  /** Expected cost of the next stronger-model call. */
  private BigDecimal strongCostPerCall() {
    return strongCalls == 0
        ? strong.estimatedDollarsPerCall()
        : strongSpent.divide(BigDecimal.valueOf(strongCalls), MathContext.DECIMAL64);
  }

  /** Dollar cost of a call from its tokens, at the usual or the stronger model's rates. */
  private BigDecimal cost(long input, long output, boolean byStrong) {
    BigDecimal in = byStrong ? strong.inputDollarsPerMillion() : settings.inputDollarsPerMillion();
    BigDecimal out =
        byStrong ? strong.outputDollarsPerMillion() : settings.outputDollarsPerMillion();
    return BigDecimal.valueOf(input)
        .multiply(in)
        .add(BigDecimal.valueOf(output).multiply(out))
        .divide(MILLION, MathContext.DECIMAL64);
  }

  /** Starts a new UTC day, loading what was already spent today. */
  private void rollOver() {
    LocalDate today = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
    if (today.equals(day)) {
      return;
    }
    day = today;
    var since = today.atStartOfDay(ZoneOffset.UTC).toInstant();
    AiUsage used = history.usedSince(since);
    AiUsage byStrong =
        strong.enabled() ? history.usedSinceByModel(since, strong.model()) : AiUsage.NONE;
    strongSpent = cost(byStrong.inputTokens(), byStrong.outputTokens(), true);
    strongCalls = byStrong.calls();
    spent =
        cost(
                used.inputTokens() - byStrong.inputTokens(),
                used.outputTokens() - byStrong.outputTokens(),
                false)
            .add(strongSpent);
    calls = used.calls();
    reserved = BigDecimal.ZERO;
    strongReserved = BigDecimal.ZERO;
    pastTests = BigDecimal.ZERO;
    log.info(
        "AI budget for {}: ${} already spent over {} call(s) ({} on {}), cap ${}",
        today,
        spent.setScale(2, RoundingMode.HALF_UP).toPlainString(),
        calls,
        strongCalls,
        strong.model(),
        settings.maxDollarsPerDay().toPlainString());
  }
}
