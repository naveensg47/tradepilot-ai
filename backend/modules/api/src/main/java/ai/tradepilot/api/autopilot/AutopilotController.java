package ai.tradepilot.api.autopilot;

import ai.tradepilot.api.market.TimeRanges;
import ai.tradepilot.execution.autopilot.TradingAccountService;
import ai.tradepilot.execution.awake.KeepAwakeService;
import ai.tradepilot.execution.awake.SleepMonitor;
import ai.tradepilot.execution.precheck.PreTradeCheck;
import ai.tradepilot.execution.precheck.PreTradeCheckRepository;
import ai.tradepilot.risk.discipline.DisciplineEngine;
import ai.tradepilot.risk.discipline.DisciplineRepository;
import ai.tradepilot.risk.discipline.KillSummary;
import ai.tradepilot.risk.discipline.KillSwitch;
import ai.tradepilot.signal.SignalSettings;
import ai.tradepilot.signal.basis.StrategyBasis;
import ai.tradepilot.signal.basis.StrategyBasisReader;
import java.security.Principal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * The Autopilot page: status and meters, the decision feed, the kill switch and the resume request
 * (ADR-0014, ADR-0020). There is deliberately no endpoint that unlocks, ends a cooldown, or applies
 * a resume early.
 */
@RestController
@RequestMapping("/api/v1/autopilot")
public class AutopilotController {

  private static final int EVENTS_SHOWN = 10;
  private static final int MAX_CHECKS = 200;

  private final DisciplineEngine engine;
  private final DisciplineRepository discipline;
  private final KillSwitch killSwitch;
  private final PreTradeCheckRepository checks;
  private final TradingAccountService accounts;
  private final SignalSettings signals;
  private final StrategyBasisReader strategies;
  private final KeepAwakeService keepAwake;
  private final SleepMonitor sleep;

  /**
   * @param engine discipline state
   * @param discipline event log
   * @param killSwitch the panic button
   * @param checks pre-trade verdicts
   * @param accounts trading modes
   * @param signals the risk each signal asks for
   * @param strategies the strategy each signal is based on (ADR-0129)
   * @param keepAwake whether this computer is kept awake (ADR-0133)
   * @param sleep when this computer last slept
   */
  public AutopilotController(
      DisciplineEngine engine,
      DisciplineRepository discipline,
      KillSwitch killSwitch,
      PreTradeCheckRepository checks,
      TradingAccountService accounts,
      SignalSettings signals,
      StrategyBasisReader strategies,
      KeepAwakeService keepAwake,
      SleepMonitor sleep) {
    this.engine = engine;
    this.discipline = discipline;
    this.killSwitch = killSwitch;
    this.checks = checks;
    this.accounts = accounts;
    this.signals = signals;
    this.strategies = strategies;
    this.keepAwake = keepAwake;
    this.sleep = sleep;
  }

  /**
   * Where the account stands now.
   *
   * @param principal signed-in user
   * @return status, meters, latency and newest events
   */
  @GetMapping("/status")
  public AutopilotStatusView status(Principal principal) {
    UUID user = Accounts.of(principal);
    return AutopilotStatusView.from(
        engine.evaluate(user),
        discipline.recentEvents(user, EVENTS_SHOWN),
        accounts.modeOf(user),
        signals.riskPct(),
        KeepAwakeView.from(keepAwake.state(), sleep.lastSleep()));
  }

  /**
   * The kill switch: closes positions, cancels orders and stops trading until a resume takes effect
   * at the next daily reset. Safe to call twice.
   *
   * @param principal signed-in user
   * @return what was closed, cancelled and any failure
   */
  @PostMapping("/kill")
  public KillSummary kill(Principal principal) {
    return killSwitch.kill(Accounts.of(principal));
  }

  /**
   * Asks to trade again after a kill; it takes effect at the next daily reset.
   *
   * @param principal signed-in user
   * @return the status with the resume time (202: accepted now, applied at the reset)
   * @throws ResponseStatusException 409 when the kill switch is not on
   */
  @PostMapping("/resume")
  @ResponseStatus(HttpStatus.ACCEPTED)
  public AutopilotStatusView resume(Principal principal) {
    UUID user = Accounts.of(principal);
    try {
      return AutopilotStatusView.from(
          killSwitch.requestResume(user),
          discipline.recentEvents(user, EVENTS_SHOWN),
          accounts.modeOf(user),
          signals.riskPct(),
          KeepAwakeView.from(keepAwake.state(), sleep.lastSleep()));
    } catch (IllegalStateException e) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, e.getMessage());
    }
  }

  /**
   * The decision feed: each signal and whether the discipline layer let it through.
   *
   * @param principal signed-in user
   * @param from only from this moment on, inclusive (optional, ADR-0117)
   * @param to only before this moment (optional)
   * @param limit maximum rows, 1 to 200
   * @return checks, newest first
   */
  @GetMapping("/checks")
  public List<PreTradeCheckView> checks(
      Principal principal,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          Instant from,
      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
          Instant to,
      @RequestParam(defaultValue = "50") int limit) {
    if (limit < 1 || limit > MAX_CHECKS) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "limit must be between 1 and " + MAX_CHECKS);
    }
    List<PreTradeCheck> recent =
        checks.recent(Accounts.of(principal), TimeRanges.of(from, to), limit);
    Map<Long, StrategyBasis> bases =
        strategies.byDecision(recent.stream().map(PreTradeCheck::decisionId).distinct().toList());
    return recent.stream().map(c -> PreTradeCheckView.from(c, bases.get(c.decisionId()))).toList();
  }
}
