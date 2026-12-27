package ai.tradepilot.risk.discipline;

import ai.tradepilot.marketdata.health.LatencyWatchdog;
import ai.tradepilot.risk.results.ResultsSize;
import ai.tradepilot.risk.results.ResultsSizer;
import ai.tradepilot.risk.shared.SharedRiskCap;
import ai.tradepilot.risk.shared.SharedRiskRule;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * The single door every trade goes through (ADR-0014: "discipline has the final say"). It runs the
 * account's discipline state and the per-trade checks, and collects every reason rather than
 * stopping at the first, so the user sees the full picture:
 *
 * <ul>
 *   <li>the account must be {@link DisciplineState#ACTIVE};
 *   <li>fewer open trades than allowed, and none on the same instrument;
 *   <li>checklist score at or above the account's minimum (ADR-0020), for the AI's trades;
 *   <li>decision freshness: at most 60 s since the candle closed;
 *   <li>a live price for the instrument in the last 5 s.
 * </ul>
 *
 * <p>It also caps the risk: the account's risk per trade, a share of it for a weaker setup
 * (ADR-0064), and after a losing trade never more than that trade risked ("no size increase after a
 * loss"; a fixed rule is held to its own last loss, not the AI's, ADR-0149). Safety modes take
 * their share from the risk the signal asks for too, so they always shrink the trade (ADR-0127),
 * and a market and trade type that lost lately gets half its size (ADR-0138). There is no override
 * parameter, on purpose.
 */
@Service
public class PreTradeGate {

  private static final Logger log = LoggerFactory.getLogger(PreTradeGate.class);

  /**
   * How far a signal's candle close may lie ahead of this server's clock (ADR-0075). Every signal
   * is made after its candle closed, so a later close means a wrong clock or candle time; a few
   * seconds cover ordinary clock drift between the exchange and this server.
   */
  static final Duration CLOCK_SKEW = Duration.ofSeconds(5);

  private final DisciplineEngine engine;
  private final TradeLedger ledger;
  private final LatencyWatchdog watchdog;
  private final DisciplineProperties properties;
  private final Clock clock;
  private final SharedRiskCap shared;
  private final ResultsSizer results;

  /**
   * @param engine discipline state of the account
   * @param ledger trades taken
   * @param watchdog per-instrument price freshness
   * @param properties freshness limits
   * @param clock time source
   */
  public PreTradeGate(
      DisciplineEngine engine,
      TradeLedger ledger,
      LatencyWatchdog watchdog,
      DisciplineProperties properties,
      Clock clock) {
    this(engine, ledger, watchdog, properties, clock, null, null);
  }

  /**
   * @param engine discipline state of the account
   * @param ledger trades taken
   * @param watchdog per-instrument price freshness
   * @param properties freshness limits
   * @param clock time source
   * @param shared the shared risk cap on trades that are the same bet (ADR-0061), or {@code null}
   */
  public PreTradeGate(
      DisciplineEngine engine,
      TradeLedger ledger,
      LatencyWatchdog watchdog,
      DisciplineProperties properties,
      Clock clock,
      SharedRiskCap shared) {
    this(engine, ledger, watchdog, properties, clock, shared, null);
  }

  /**
   * @param engine discipline state of the account
   * @param ledger trades taken
   * @param watchdog per-instrument price freshness
   * @param properties freshness limits
   * @param clock time source
   * @param shared the shared risk cap on trades that are the same bet (ADR-0061), or {@code null}
   * @param results sizing by the market's recent results (ADR-0138), or {@code null}
   */
  @Autowired
  public PreTradeGate(
      DisciplineEngine engine,
      TradeLedger ledger,
      LatencyWatchdog watchdog,
      DisciplineProperties properties,
      Clock clock,
      SharedRiskCap shared,
      ResultsSizer results) {
    this.engine = engine;
    this.ledger = ledger;
    this.watchdog = watchdog;
    this.properties = properties;
    this.clock = clock;
    this.shared = shared;
    this.results = results;
  }

  /**
   * Checks one trade for one account.
   *
   * @param userId account owner
   * @param request the trade
   * @return the verdict with every veto
   */
  public PreTradeVerdict check(UUID userId, PreTradeRequest request) {
    DisciplineStatus status = engine.evaluate(userId);
    DisciplineSettings s = status.settings();
    Instant now = clock.instant();
    List<Veto> vetoes = new ArrayList<>();

    if (!mayTrade(status, request)) {
      vetoes.add(new Veto(VetoCode.of(status.state()), status.reasons().getFirst()));
    }
    List<String> open = ledger.openSymbols(userId);
    if (open.contains(request.symbol())) {
      vetoes.add(
          new Veto(
              VetoCode.ALREADY_IN_TRADE,
              "Already in a %s trade; one at a time per market.".formatted(request.symbol())));
    } else if (open.size() >= s.maxOpenPositions()) {
      vetoes.add(
          new Veto(
              VetoCode.MAX_OPEN_POSITIONS,
              "%d trades already open (limit %d).".formatted(open.size(), s.maxOpenPositions())));
    }
    Integer score = request.checklistScore();
    if (!request.fixedRule() && (score == null || score < s.minChecklistScore())) {
      vetoes.add(
          new Veto(
              VetoCode.LOW_SCORE,
              score == null
                  ? "Signal has no score."
                  : "Score %d is below your minimum of %d."
                      .formatted(score, s.minChecklistScore())));
    }
    Duration age = Duration.between(request.candleCloseTime(), now);
    if (age.compareTo(CLOCK_SKEW.negated()) < 0) {
      vetoes.add(
          new Veto(
              VetoCode.STALE_DECISION,
              "Signal is dated %d s in the future; the clock or the candle time is wrong."
                  .formatted(-age.toSeconds())));
    } else if (age.compareTo(properties.maxDecisionAge()) > 0) {
      vetoes.add(
          new Veto(
              VetoCode.STALE_DECISION,
              "Signal is %d s old; the limit is %d s."
                  .formatted(age.toSeconds(), properties.maxDecisionAge().toSeconds())));
    }
    Duration tickAge = watchdog.lastTickAge(request.symbol());
    if (tickAge == null || tickAge.compareTo(properties.maxTickAge()) > 0) {
      vetoes.add(
          new Veto(
              VetoCode.NO_LIVE_PRICE,
              tickAge == null
                  ? "No live %s price yet.".formatted(request.symbol())
                  : "No live %s price for %d s.".formatted(request.symbol(), tickAge.toSeconds())));
    }

    BigDecimal beforeResults =
        DisciplineRules.allowedRisk(
            s,
            lastComparable(userId, request),
            status.sizeCut().of(request.requestedRiskPct()),
            request.quality().riskShare());
    ResultsSize recent = resultsSize(userId, request, status.sizeCut());
    BigDecimal risk =
        recent.cut()
            ? beforeResults
                .multiply(recent.share())
                .setScale(4, RoundingMode.DOWN)
                .stripTrailingZeros()
            : beforeResults;
    if (shared != null && !open.isEmpty()) {
      SharedRiskRule.Result capped =
          shared.cap(
              request.symbol(), request.direction(), risk, s.riskPct(), ledger.openTrades(userId));
      if (capped.riskPct().signum() > 0) {
        risk = capped.riskPct();
      } else {
        // Nothing left: vetoed; the stored check keeps the uncapped figure (it must be positive).
        vetoes.add(new Veto(VetoCode.SHARED_RISK, capped.why()));
      }
    }

    if (risk.signum() <= 0) {
      // IR-05: never send (or store) a zero-risk trade. The check row needs a positive figure, so
      // it keeps the trader's per-trade setting, which is never above what they configured.
      vetoes.add(
          new Veto(
              VetoCode.RISK_TOO_SMALL,
              "The risk left for this trade after your limits rounds to 0%, so it was skipped."));
      risk = s.riskPct();
    }

    PreTradeVerdict verdict =
        new PreTradeVerdict(
            vetoes.isEmpty(),
            status.state(),
            vetoes,
            risk,
            usualRisk(userId, status, request, open, recent, beforeResults, risk),
            recent,
            cutWhy(status.sizeCut(), recent));
    if (verdict.allowed()) {
      log.info(
          "Pre-trade check PASSED for user {} {} {} (score {}, {}, risk {}%)",
          userId,
          request.symbol(),
          request.direction(),
          score,
          request.quality().grade(),
          risk.toPlainString());
    } else {
      log.info(
          "Pre-trade check VETOED for user {} {} {}: {}",
          userId,
          request.symbol(),
          request.direction(),
          vetoes.stream().map(v -> v.code().name()).toList());
    }
    return verdict;
  }

  /**
   * The trade whose loss caps this one's size ("no size increase after a loss"): the newest closed
   * trade, or for a fixed rule the newest closed trend trade (ADR-0149), so a small loss of the AI
   * does not halve the next trend trade.
   *
   * @return the trade, or {@code null} when there is none
   */
  private TradeLedger.ClosedTrade lastComparable(UUID userId, PreTradeRequest request) {
    return request.fixedRule()
        ? ledger.lastTrendTrade(userId).orElse(null)
        : ledger.recentClosed(userId, 1).stream().findFirst().orElse(null);
  }

  /**
   * What the market's recent results do to this trade's size (ADR-0138). A fixed rule was tested at
   * one size, so it keeps it.
   */
  private ResultsSize resultsSize(UUID userId, PreTradeRequest request, SizeCut safety) {
    return results == null || request.fixedRule()
        ? ResultsSize.USUAL
        : results.of(userId, request.symbol(), request.style(), safety.share());
  }

  /**
   * Whether the account's state lets this trade through: nothing is paused, or the only thing in
   * the way is the pause around the very news the trade is made on (ADR-0168).
   */
  private static boolean mayTrade(DisciplineStatus status, PreTradeRequest request) {
    return status.active()
        || (request.newsTrade()
            && status.state() == DisciplineState.BLACKOUT
            && status.reasons().size() == 1);
  }

  /** Why the trade is smaller than usual, in plain words, or {@code null} when it is not. */
  private static String cutWhy(SizeCut safety, ResultsSize recent) {
    List<String> why = new ArrayList<>();
    if (safety.active()) {
      why.add("a safety mode is on");
    }
    if (recent.cut()) {
      why.add(recent.why());
    }
    return why.isEmpty() ? null : String.join(" and ", why);
  }

  /**
   * The risk the trade would take without the cuts for safety modes (ADR-0127) and recent results
   * (ADR-0138), so the order can be sized as a share of its usual size. With a safety mode on, the
   * after-loss cap is left out: the last trade may itself have been cut.
   */
  private BigDecimal usualRisk(
      UUID userId,
      DisciplineStatus status,
      PreTradeRequest request,
      List<String> open,
      ResultsSize recent,
      BigDecimal beforeResults,
      BigDecimal risk) {
    boolean safety = status.sizeCut().active();
    if (!safety && !recent.cut()) {
      return risk;
    }
    BigDecimal setting = status.sizeCut().usualRiskPct();
    BigDecimal usual =
        safety
            ? DisciplineRules.allowedRisk(
                status.settings().with(DisciplineSetting.RISK_PCT, setting),
                null,
                request.requestedRiskPct(),
                request.quality().riskShare())
            : beforeResults;
    if (shared == null || open.isEmpty()) {
      return usual;
    }
    return shared
        .cap(request.symbol(), request.direction(), usual, setting, ledger.openTrades(userId))
        .riskPct();
  }

  /**
   * The final admission fence (IR-14, ADR-0077): checks an approved entry again right before its
   * order is sent. Between the check and the send the account can change: the kill switch, a day
   * locked by a loss, a good day switching to half size, sleep mode, a setting tightened now, or
   * the signal getting too old. Capacity is not checked again: the entry lock and the trade's own
   * row already hold it (ADR-0075), and that row would count against itself.
   *
   * <p>It never raises risk. When the risk the account would allow now is lower than the approved
   * risk, the approval is stale and the order is not sent; the next signal is checked under the new
   * limits. The cut for recent results (ADR-0138) is not a limit and is left out here: a trade that
   * closes in these seconds must not cancel an order whose risk is within every limit.
   *
   * @param userId account owner
   * @param request the trade as it was checked
   * @param approvedRiskPct the risk the check allowed, percent of equity
   * @return why the order must not be sent, or empty when the approval still holds
   */
  public Optional<String> fence(UUID userId, PreTradeRequest request, BigDecimal approvedRiskPct) {
    DisciplineStatus status = engine.evaluate(userId);
    if (!mayTrade(status, request)) {
      return Optional.of(
          "Your limits changed before the order was sent: " + status.reasons().getFirst());
    }
    Duration age = Duration.between(request.candleCloseTime(), clock.instant());
    if (age.compareTo(CLOCK_SKEW.negated()) < 0 || age.compareTo(properties.maxDecisionAge()) > 0) {
      return Optional.of(
          "The signal was %d s old by the time the order was ready (limit %d s), so it was skipped."
              .formatted(age.toSeconds(), properties.maxDecisionAge().toSeconds()));
    }
    DisciplineSettings s = status.settings();
    BigDecimal now =
        DisciplineRules.allowedRisk(
            s,
            lastComparable(userId, request),
            status.sizeCut().of(request.requestedRiskPct()),
            request.quality().riskShare());
    if (shared != null) {
      // The trade's own row is already open on this market (one per market, V42): leave it out.
      List<TradeLedger.OpenTrade> others =
          ledger.openTrades(userId).stream()
              .filter(t -> !t.symbol().equals(request.symbol()))
              .toList();
      if (!others.isEmpty()) {
        now = shared.cap(request.symbol(), request.direction(), now, s.riskPct(), others).riskPct();
      }
    }
    if (now.compareTo(approvedRiskPct) < 0) {
      log.info(
          "Fence: user {} {} approved at {}% but limits now allow {}%; order not sent",
          userId, request.symbol(), approvedRiskPct.toPlainString(), now.toPlainString());
      return Optional.of(
          "Your limits tightened before the order was sent (risk now %s%%, approved %s%%), so it"
                  .formatted(
                      now.stripTrailingZeros().toPlainString(),
                      approvedRiskPct.stripTrailingZeros().toPlainString())
              + " was skipped. The next signal is checked with the new limits.");
    }
    return Optional.empty();
  }
}
