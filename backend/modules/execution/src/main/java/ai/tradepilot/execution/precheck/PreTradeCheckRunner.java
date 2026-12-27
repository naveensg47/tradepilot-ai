package ai.tradepilot.execution.precheck;

import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.execution.autopilot.BracketOrderPlacer;
import ai.tradepilot.execution.autopilot.TradingAccountService;
import ai.tradepilot.execution.autopilot.TradingMode;
import ai.tradepilot.risk.discipline.DisciplineEngine;
import ai.tradepilot.risk.discipline.DisciplineProfile;
import ai.tradepilot.risk.discipline.ExchangeSyncStatus;
import ai.tradepilot.risk.discipline.PreTradeGate;
import ai.tradepilot.risk.discipline.PreTradeRequest;
import ai.tradepilot.risk.discipline.PreTradeVerdict;
import ai.tradepilot.risk.discipline.Veto;
import ai.tradepilot.risk.discipline.VetoCode;
import ai.tradepilot.risk.quality.SetupQuality;
import ai.tradepilot.risk.quality.SetupQualityRule;
import ai.tradepilot.signal.SignalSettings;
import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.SignalCreatedEvent;
import ai.tradepilot.signal.decision.TradeSignal;
import ai.tradepilot.signal.newsmove.NewsMoveRule;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Puts every new signal through the discipline layer for every account, at once, and stores the
 * verdict (Phase 2b). An allowed check of an account in exchange mode is sent straight on as a
 * bracket order (Phase 2c, ADR-0024): only an allowed check may lead to an order, sized with the
 * check's allowed risk. The setup's grade (ADR-0064) decides whether that is the full per-trade
 * risk or a share of it. In paper mode the allowed check is a paper trade, as in Phase 2b.
 *
 * <p>Runs on the analysis thread that published the signal, right after it was stored, so the
 * decision-freshness rule measures the real delay from the candle close. Each account's check, its
 * record and its order run under the account's {@link EntryLock} (ADR-0075), so two signals that
 * arrive together never both see the same open trades.
 */
@Component
public class PreTradeCheckRunner {

  private static final Logger log = LoggerFactory.getLogger(PreTradeCheckRunner.class);

  private final PreTradeGate gate;
  private final DisciplineEngine engine;
  private final PreTradeCheckRepository checks;
  private final SignalSettings signals;
  private final TradingAccountService accounts;
  private final BracketOrderPlacer placer;
  private final Clock clock;
  private final SetupQualityRule quality;
  private final ExchangeSyncStatus sync;
  private final EntryLock entryLock;
  private final DecisionAudience audience;

  /**
   * @param gate the discipline layer's pre-trade gate
   * @param engine lists the accounts
   * @param checks verdict store
   * @param signals the risk each plan was sized for
   * @param accounts each account's trading mode
   * @param placer sends bracket orders
   * @param clock time source
   * @param quality grades each setup for its size (ADR-0064)
   * @param sync whether the exchange was checked clean since the last pass (ADR-0068)
   * @param entryLock one entry at a time per account (ADR-0075)
   */
  public PreTradeCheckRunner(
      PreTradeGate gate,
      DisciplineEngine engine,
      PreTradeCheckRepository checks,
      SignalSettings signals,
      TradingAccountService accounts,
      BracketOrderPlacer placer,
      Clock clock,
      SetupQualityRule quality,
      ExchangeSyncStatus sync,
      EntryLock entryLock) {
    this(
        gate,
        engine,
        checks,
        signals,
        accounts,
        placer,
        clock,
        quality,
        sync,
        entryLock,
        DecisionAudience.EVERYONE);
  }

  /**
   * @param gate the discipline layer's pre-trade gate
   * @param engine lists the accounts
   * @param checks verdict store
   * @param signals the risk each plan was sized for
   * @param accounts each account's trading mode
   * @param placer sends bracket orders
   * @param clock time source
   * @param quality grades each setup for its size (ADR-0064)
   * @param sync whether the exchange was checked clean since the last pass (ADR-0068)
   * @param entryLock one entry at a time per account (ADR-0075)
   * @param audience which accounts a decision is for; a re-entry only for its own account (IR-10)
   */
  @Autowired
  public PreTradeCheckRunner(
      PreTradeGate gate,
      DisciplineEngine engine,
      PreTradeCheckRepository checks,
      SignalSettings signals,
      TradingAccountService accounts,
      BracketOrderPlacer placer,
      Clock clock,
      SetupQualityRule quality,
      ExchangeSyncStatus sync,
      EntryLock entryLock,
      DecisionAudience audience) {
    this.audience = audience;
    this.sync = sync;
    this.entryLock = entryLock;
    this.gate = gate;
    this.engine = engine;
    this.checks = checks;
    this.signals = signals;
    this.accounts = accounts;
    this.placer = placer;
    this.clock = clock;
    this.quality = quality;
  }

  /**
   * Checks a new signal for every account it is for: every account for a market read, only the
   * stopped trade's own account for a re-entry (IR-10).
   *
   * @param event the stored signal
   */
  @EventListener
  public void onSignalCreated(SignalCreatedEvent event) {
    Decision d = event.decision();
    TradeSignal s = d.signal();
    Integer score = s.checklist() == null ? null : s.checklist().score();
    boolean fixedRule = s.setupType() != null && s.setupType().byFixedRule();
    boolean newsTrade = s.setupType() == SetupType.NEWS_FIRST_MOVE;
    // A fixed rule has no conviction or score to grade, and was tested at one size (ADR-0130).
    SetupQuality graded =
        fixedRule
            ? SetupQuality.UNGRADED
            : quality.grade(
                s.conviction(),
                score,
                d.bigPicture() == null ? null : d.bigPicture().agrees(s.direction()));
    log.info("Decision {} {} sizing: {}", d.id(), d.symbol(), graded.why());
    PreTradeRequest request =
        new PreTradeRequest(
            d.symbol(),
            s.direction(),
            score,
            d.candleOpenTime().plus(d.timeframe().duration()),
            newsTrade ? signals.riskPct().min(NewsMoveRule.MAX_RISK_PCT) : signals.riskPct(),
            graded,
            fixedRule,
            s.horizon() == null ? null : s.horizon().style(),
            newsTrade);
    Optional<UUID> onlyFor = audience.onlyFor(d.id());
    onlyFor.ifPresent(
        u -> log.info("Decision {} {} is a re-entry for user {} only", d.id(), d.symbol(), u));
    for (DisciplineProfile account : engine.accounts()) {
      if (onlyFor.isPresent() && !onlyFor.get().equals(account.userId())) {
        continue;
      }
      try {
        boolean ran = entryLock.runExclusive(account.userId(), () -> check(d, request, account));
        if (!ran) {
          log.warn(
              "Decision {} {} not checked for user {}: busy", d.id(), d.symbol(), account.userId());
        }
      } catch (RuntimeException e) {
        log.error(
            "Pre-trade check of decision {} failed for user {}; no trade",
            d.id(),
            account.userId(),
            e);
      }
    }
  }

  /**
   * Turns an allowed exchange-mode verdict into a veto while the app has not yet finished a clean
   * check of the exchange (ADR-0068), so the stored check says why no order was sent instead of
   * recording a trade that never reached the exchange.
   *
   * @param v the gate's verdict
   * @param mode the account's trading mode
   * @param exchangeReady whether the last exchange check was clean
   * @return the verdict, or a veto when exchange orders must wait
   */
  static PreTradeVerdict notVerifiedYet(
      PreTradeVerdict v, TradingMode mode, boolean exchangeReady) {
    if (!v.allowed() || mode != TradingMode.EXCHANGE || exchangeReady) {
      return v;
    }
    return new PreTradeVerdict(
        false,
        v.state(),
        List.of(
            new Veto(
                VetoCode.EXCHANGE_NOT_VERIFIED,
                "Waiting for a clean check of the exchange before new orders")),
        v.allowedRiskPct());
  }

  /** Runs and stores one account's check, and sends the order when allowed in exchange mode. */
  private void check(Decision d, PreTradeRequest request, DisciplineProfile account) {
    TradingMode mode = accounts.modeOf(account.userId());
    SetupType setup = d.signal().setupType();
    if (mode == TradingMode.PAPER
        && (setup == SetupType.RANGE_TRIAL || setup == SetupType.NEWS_FIRST_MOVE)) {
      // Both are judged on real testnet orders: a paper trade has the usual size, and it cannot
      // show how fast an order fills right after news.
      log.info("Decision {} {}: {} makes no paper trades", d.id(), d.symbol(), setup);
      return;
    }
    PreTradeVerdict v =
        notVerifiedYet(
            gate.check(account.userId(), request),
            mode,
            mode == TradingMode.EXCHANGE && sync.readyForEntry(account.userId()));
    Instant now = clock.instant();
    BigDecimal risk = v.allowedRiskPct();
    Optional<Long> stored =
        checks.save(
            new PreTradeCheck(
                null,
                d.id(),
                account.userId(),
                d.symbol(),
                request.direction().name(),
                request.checklistScore(),
                v.allowed(),
                v.state(),
                v.vetoes(),
                risk,
                now,
                mode,
                request.quality().grade(),
                v.results().share()));
    if (stored.isEmpty()) {
      log.info("Decision {} already checked for user {}", d.id(), account.userId());
    } else if (!v.allowed()) {
      log.info(
          "Decision {} {} BLOCKED for user {}: {}",
          d.id(),
          d.symbol(),
          account.userId(),
          v.vetoes().stream().map(x -> x.message()).toList());
    } else if (mode == TradingMode.PAPER) {
      log.info(
          "Decision {} {} TAKEN (paper) for user {} at {}% risk ({})",
          d.id(), d.symbol(), account.userId(), risk.toPlainString(), request.quality().grade());
    } else {
      log.info(
          "Decision {} {} TAKEN for user {} at {}% risk ({}): sending the bracket order",
          d.id(), d.symbol(), account.userId(), risk.toPlainString(), request.quality().grade());
      placer.place(
          d,
          stored.get(),
          account.userId(),
          risk,
          v.usualRiskPct(),
          v.cutWhy(),
          account.settings().maxLeverage(),
          () -> gate.fence(account.userId(), request, risk));
    }
  }
}
