package ai.tradepilot.execution.awake;

import ai.tradepilot.execution.autopilot.TradingAccountService;
import ai.tradepilot.risk.discipline.DisciplineProfile;
import ai.tradepilot.risk.discipline.DisciplineRepository;
import ai.tradepilot.risk.discipline.TradeLedger;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Keeps the computer awake while the autopilot is on (ADR-0133).
 *
 * <p>"On" is everything except the kill switch: a cooldown, a news pause or a locked day ends by
 * itself and needs the app running to end on time. After a kill the computer stays awake while a
 * trade is still open, and again once a resume was asked for.
 */
@Service
public class KeepAwakeService {

  private static final Logger log = LoggerFactory.getLogger(KeepAwakeService.class);

  private final KeepAwakeSettings settings;
  private final SleepBlocker blocker;
  private final TradingAccountService accounts;
  private final DisciplineRepository profiles;
  private final TradeLedger trades;
  private final Clock clock;
  private volatile KeepAwakeState state;

  /**
   * @param settings the switch
   * @param blocker holds the computer awake
   * @param accounts which account trades on Delta
   * @param profiles kill switch and resume times
   * @param trades open trades
   * @param clock time source
   */
  public KeepAwakeService(
      KeepAwakeSettings settings,
      SleepBlocker blocker,
      TradingAccountService accounts,
      DisciplineRepository profiles,
      TradeLedger trades,
      Clock clock) {
    this.settings = settings;
    this.blocker = blocker;
    this.accounts = accounts;
    this.profiles = profiles;
    this.trades = trades;
    this.clock = clock;
    // Until the first check nothing is held yet.
    this.state = settings.enabled() ? KeepAwakeState.NOT_NEEDED : KeepAwakeState.SWITCHED_OFF;
  }

  /**
   * Holds or releases the computer to match the autopilot. When the database cannot be read the
   * last answer stands, so a short database problem never lets the computer sleep.
   */
  @Scheduled(
      initialDelayString = "${tradepilot.keep-awake.initial-delay:10s}",
      fixedDelayString = "${tradepilot.keep-awake.check-every:30s}")
  public void check() {
    try {
      KeepAwakeState next = next();
      if (next != state) {
        log.debug("Keep awake: {} -> {}", state, next);
        state = next;
      }
    } catch (RuntimeException e) {
      log.warn("Keep-awake check failed, nothing changed: {}", e.getMessage());
    }
  }

  /**
   * @return whether the computer is being kept awake, as of the last check
   */
  public KeepAwakeState state() {
    return state;
  }

  /**
   * Whether the autopilot may trade or still looks after a trade.
   *
   * @return {@code true} when a sleeping computer would matter
   */
  public boolean autopilotOn() {
    Optional<UUID> owner = accounts.designatedOwner();
    return profiles.findAll().stream()
        .filter(p -> owner.isEmpty() || owner.get().equals(p.userId()))
        .anyMatch(this::on);
  }

  /** One account: not killed, coming back from a kill, or with a trade still open. */
  private boolean on(DisciplineProfile p) {
    return !p.isKilled(clock.instant())
        || p.resumeAt() != null
        || !trades.openSymbols(p.userId()).isEmpty();
  }

  /** Applies the rules and returns the resulting state. */
  private KeepAwakeState next() {
    if (!settings.enabled()) {
      return KeepAwakeState.SWITCHED_OFF;
    }
    if (!blocker.supported()) {
      return KeepAwakeState.NOT_SUPPORTED;
    }
    if (!autopilotOn()) {
      blocker.release();
      return KeepAwakeState.NOT_NEEDED;
    }
    return blocker.hold() ? KeepAwakeState.ON : KeepAwakeState.FAILED;
  }
}
