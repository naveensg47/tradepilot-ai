package ai.tradepilot.execution.precheck;

import ai.tradepilot.risk.discipline.DisciplineEngine;
import ai.tradepilot.risk.discipline.DisciplineProfile;
import ai.tradepilot.risk.discipline.PreTradeGate;
import ai.tradepilot.risk.discipline.PreTradeRequest;
import ai.tradepilot.risk.discipline.PreTradeVerdict;
import ai.tradepilot.signal.SignalSettings;
import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.SignalCreatedEvent;
import ai.tradepilot.signal.decision.TradeSignal;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Puts every new signal through the discipline layer for every account, at once, and stores the
 * verdict (Phase 2b). This is the exact spot where Phase 2c places the bracket order: only an
 * allowed check may lead to an order, sized with the check's allowed risk.
 *
 * <p>Runs on the analysis thread that published the signal, right after it was stored, so the
 * decision-freshness rule measures the real delay from the candle close.
 */
@Component
public class PreTradeCheckRunner {

  private static final Logger log = LoggerFactory.getLogger(PreTradeCheckRunner.class);

  private final PreTradeGate gate;
  private final DisciplineEngine engine;
  private final PreTradeCheckRepository checks;
  private final SignalSettings signals;
  private final Clock clock;

  /**
   * @param gate the discipline layer's pre-trade gate
   * @param engine lists the accounts
   * @param checks verdict store
   * @param signals the risk each plan was sized for
   * @param clock time source
   */
  public PreTradeCheckRunner(
      PreTradeGate gate,
      DisciplineEngine engine,
      PreTradeCheckRepository checks,
      SignalSettings signals,
      Clock clock) {
    this.gate = gate;
    this.engine = engine;
    this.checks = checks;
    this.signals = signals;
    this.clock = clock;
  }

  /**
   * Checks a new signal for every account.
   *
   * @param event the stored signal
   */
  @EventListener
  public void onSignalCreated(SignalCreatedEvent event) {
    Decision d = event.decision();
    TradeSignal s = d.signal();
    PreTradeRequest request =
        new PreTradeRequest(
            d.symbol(),
            s.direction(),
            s.checklist() == null ? null : s.checklist().score(),
            d.candleOpenTime().plus(d.timeframe().duration()),
            signals.riskPct());
    for (DisciplineProfile account : engine.accounts()) {
      try {
        check(d, request, account);
      } catch (RuntimeException e) {
        log.error(
            "Pre-trade check of decision {} failed for user {}; no trade",
            d.id(),
            account.userId(),
            e);
      }
    }
  }

  /** Runs and stores one account's check. */
  private void check(Decision d, PreTradeRequest request, DisciplineProfile account) {
    PreTradeVerdict v = gate.check(account.userId(), request);
    Instant now = clock.instant();
    BigDecimal risk = v.allowedRiskPct();
    boolean stored =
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
                now));
    if (!stored) {
      log.info("Decision {} already checked for user {}", d.id(), account.userId());
    } else if (v.allowed()) {
      log.info(
          "Decision {} {} TAKEN (paper) for user {} at {}% risk",
          d.id(), d.symbol(), account.userId(), risk.toPlainString());
    } else {
      log.info(
          "Decision {} {} BLOCKED for user {}: {}",
          d.id(),
          d.symbol(),
          account.userId(),
          v.vetoes().stream().map(x -> x.message()).toList());
    }
  }
}
