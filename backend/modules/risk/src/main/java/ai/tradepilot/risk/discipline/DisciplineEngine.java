package ai.tradepilot.risk.discipline;

import ai.tradepilot.context.calendar.EconomicEvent;
import ai.tradepilot.context.calendar.EventCalendar;
import ai.tradepilot.marketdata.health.FeedHealth;
import ai.tradepilot.marketdata.health.LatencyWatchdog;
import ai.tradepilot.risk.sleep.SleepMode;
import ai.tradepilot.risk.sleep.SleepSettings;
import ai.tradepilot.risk.sleep.SleepStatus;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * The discipline state machine of each account (HLD "Discipline layer", ADR-0014). Nothing is kept
 * in memory: every evaluation rebuilds the counters from the trade ledger and the stored profile,
 * so a restart never resets a lockout.
 *
 * <p>Rules, strongest first:
 *
 * <ol>
 *   <li><b>KILLED</b>: kill switch pressed; ends only at the reset after a resume is requested;
 *   <li><b>LOCKED_FOR_DAY</b>: today's realised loss reached the limit, the day's trades are used
 *       up, or today's gain reached the good-day level and the trader chose to stop then
 *       (ADR-0072); once entered, it holds until the next daily reset even if the numbers change;
 *   <li><b>PAUSED</b>: the latency watchdog reports late, missing or untrustworthy prices;
 *   <li><b>BLACKOUT</b>: a high-impact event is within the configured window;
 *   <li><b>COOLDOWN</b>: the newest closed trades are a losing streak and the break has not ended.
 * </ol>
 *
 * <p>A good day the trader chose to keep trading after (ADR-0072) is not a state: the rest of the
 * day's trades risk half as much, shown in {@link DisciplineStatus#goodDay()}.
 *
 * <p>Each change of state is written once to {@code discipline_event} (compare-and-set on the
 * profile's last state). A scheduled pass evaluates every account every 15 s, so trips and resets
 * are recorded even when nobody has the app open, and due pending loosening changes are applied.
 */
@Service
public class DisciplineEngine {

  private static final Logger log = LoggerFactory.getLogger(DisciplineEngine.class);

  private final DisciplineRepository repository;
  private final TradeLedger ledger;
  private final EventCalendar calendar;
  private final LatencyWatchdog watchdog;
  private final ExchangeSyncStatus sync;
  private final SleepMode sleep;
  private final DisciplineProperties properties;
  private final Clock clock;

  /**
   * @param repository profiles, pending changes and events
   * @param ledger trades taken
   * @param calendar high-impact events
   * @param watchdog feed latency
   * @param sync whether the account matches the exchange (Phase 2c reconciliation)
   * @param sleep whether the trader is asleep or away (safer limits, ADR-0052)
   * @param properties reset zone and freshness rules
   * @param clock time source
   */
  public DisciplineEngine(
      DisciplineRepository repository,
      TradeLedger ledger,
      EventCalendar calendar,
      LatencyWatchdog watchdog,
      ExchangeSyncStatus sync,
      SleepMode sleep,
      DisciplineProperties properties,
      Clock clock) {
    this.repository = repository;
    this.ledger = ledger;
    this.calendar = calendar;
    this.watchdog = watchdog;
    this.sync = sync;
    this.sleep = sleep;
    this.properties = properties;
    this.clock = clock;
  }

  /**
   * Loads an account's profile, applying any pending loosening whose reset has passed and ending a
   * kill whose resume time has come.
   *
   * @param userId account owner
   * @return the profile as it stands now
   */
  public DisciplineProfile profile(UUID userId) {
    Instant now = clock.instant();
    DisciplineProfile profile = repository.loadOrCreate(userId, DisciplineSettings.defaults(), now);
    boolean changed = false;
    for (PendingSettingChange p : repository.findPending(userId)) {
      if (!now.isBefore(p.appliesAt())) {
        repository.updateSetting(userId, p.setting(), p.newValue(), now);
        repository.resolvePending(p.id(), true, now);
        repository.append(
            event(
                userId,
                DisciplineEventType.SETTING_APPLIED,
                p.setting().key(),
                "%s is now %s (was %s)"
                    .formatted(
                        p.setting().label(),
                        p.newValue().toPlainString(),
                        p.oldValue().toPlainString()),
                now));
        log.info("User {}: pending {} = {} applied at reset", userId, p.setting(), p.newValue());
        changed = true;
      }
    }
    if (profile.killedAt() != null
        && profile.resumeAt() != null
        && !now.isBefore(profile.resumeAt())) {
      repository.clearKill(userId, now);
      repository.append(
          event(
              userId,
              DisciplineEventType.RESUMED,
              DisciplineState.KILLED.name(),
              "Trading resumed at the daily reset",
              now));
      log.info("User {}: kill switch ended at the reset", userId);
      changed = true;
    }
    return changed ? repository.loadOrCreate(userId, DisciplineSettings.defaults(), now) : profile;
  }

  /**
   * Evaluates one account now and records a change of state.
   *
   * @param userId account owner
   * @return the status
   */
  public DisciplineStatus evaluate(UUID userId) {
    DisciplineProfile profile = profile(userId);
    DisciplineStatus status = compute(profile, clock.instant());
    record(profile, status);
    noteGoodDay(profile.userId(), status);
    return status;
  }

  /**
   * Every account with a profile, creating default profiles for active users that have none.
   *
   * @return the accounts' profiles
   */
  public List<DisciplineProfile> accounts() {
    int created = repository.ensureProfiles(DisciplineSettings.defaults(), clock.instant());
    if (created > 0) {
      log.info("Created {} discipline profile(s) with default limits", created);
    }
    return repository.findAll();
  }

  /** Evaluates every account, so trips and resets are logged without anyone watching. */
  @Scheduled(
      fixedDelayString = "${tradepilot.discipline.evaluate-every:15s}",
      initialDelayString = "${tradepilot.discipline.evaluate-every:15s}")
  public void evaluateAll() {
    try {
      for (DisciplineProfile p : accounts()) {
        evaluate(p.userId());
      }
    } catch (RuntimeException e) {
      log.error("Discipline evaluation pass failed", e);
    }
  }

  /** Computes the status from the profile, the ledger, the calendar and the watchdog. */
  DisciplineStatus compute(DisciplineProfile profile, Instant now) {
    UUID user = profile.userId();
    SleepStatus asleep = sleepStatus(user);
    // While asleep the safer overlay is what every check below, the gate and sizing see (ADR-0052).
    DisciplineSettings s =
        asleep.asleep() ? SleepOverlay.apply(profile.settings()) : profile.settings();
    Instant lastReset = DailyReset.last(now, properties.resetZone());
    Instant nextReset = DailyReset.next(now, properties.resetZone());

    BigDecimal equity = ledger.equityAt(user, lastReset);
    BigDecimal pnlToday = ledger.realizedPnlSince(user, lastReset);
    BigDecimal lossLimit = DisciplineRules.lossLimit(equity, s);
    int tradesToday = ledger.entriesSince(user, lastReset);
    int open = ledger.openSymbols(user).size();
    List<TradeLedger.ClosedTrade> recent = ledger.recentClosed(user, s.lossStreak());
    int streak = DisciplineRules.lossStreak(recent);
    Instant cooldownUntil = DisciplineRules.cooldownUntil(recent, s, now);
    Optional<EconomicEvent> blackout = blackoutEvent(s, now);
    FeedHealth feed = watchdog.health();
    BigDecimal goodDayTarget = DisciplineRules.goodDayTarget(equity, s);
    // Reached when today's realised profit passed the level at any point, not only now (IR-18):
    // a win followed by a loss between two evaluations still protects the day. The stored event
    // keeps it after a restart even if the level moves with the wallet balance.
    boolean goodDay =
        goodDayTarget != null
            && (DisciplineRules.goodDayReached(
                    ledger.peakRealizedPnlSince(user, lastReset).max(pnlToday), goodDayTarget)
                || repository.hasEventSince(
                    user, DisciplineEventType.GOOD_DAY_PROTECTED, lastReset));
    boolean goodDayStop = goodDay && s.goodDayStops();

    Map<DisciplineState, Reason> reasons = new EnumMap<>(DisciplineState.class);
    if (profile.isKilled(now)) {
      reasons.put(
          DisciplineState.KILLED,
          new Reason(
              profile.resumeAt() == null
                  ? "You pressed the kill switch. Ask to resume and trading restarts at midnight."
                  : "You pressed the kill switch. Trading restarts at midnight.",
              profile.resumeAt()));
    }
    boolean lossHit = DisciplineRules.lossLimitHit(pnlToday, lossLimit);
    boolean tradesUsed = DisciplineRules.tradesUsed(tradesToday, s);
    if (lossHit
        || tradesUsed
        || goodDayStop
        || repository.enteredStateSince(user, DisciplineState.LOCKED_FOR_DAY, lastReset)) {
      String why =
          lossHit
              ? "Today's loss reached your limit of %s. Trading restarts at midnight."
                  .formatted(money(lossLimit))
              : tradesUsed
                  ? "All %d trades for today are used. Trading restarts at midnight."
                      .formatted(s.maxTradesPerDay())
                  : goodDayStop
                      ? ("Good day protected: today's gain passed %s, and you chose to stop after"
                              + " a good day. New trades wait until midnight.")
                          .formatted(money(goodDayTarget))
                      : "Today's limit was reached earlier. Trading restarts at midnight.";
      reasons.put(DisciplineState.LOCKED_FOR_DAY, new Reason(why, nextReset));
    }
    Optional<String> mismatch = syncProblem(user);
    if (!feed.healthy() || mismatch.isPresent()) {
      // Both causes share one PAUSED reason; a mismatch has no known end time.
      List<String> why = new ArrayList<>();
      if (!feed.healthy()) {
        why.add(feed.reason() + ".");
      }
      mismatch.ifPresent(m -> why.add(m + " New trades wait until it is fixed."));
      reasons.put(
          DisciplineState.PAUSED,
          new Reason(
              "Paused: " + String.join(" ", why), mismatch.isPresent() ? null : feed.resumesAt()));
    }
    blackout.ifPresent(e ->
        reasons.put(
            DisciplineState.BLACKOUT,
            new Reason(
                "Big news: %s. No new trades until %d minutes after it."
                    .formatted(e.title(), s.blackoutAfterMinutes()),
                e.eventTime().plus(Duration.ofMinutes(s.blackoutAfterMinutes())))));
    if (cooldownUntil != null) {
      reasons.put(
          DisciplineState.COOLDOWN,
          new Reason(
              "%d losses in a row. Taking a %d-minute break%s."
                  .formatted(
                      streak,
                      s.cooldownMinutes(),
                      asleep.asleep() ? " (an hour longer in sleep mode)" : ""),
              cooldownUntil));
    }

    // A good day kept trading at half size (ADR-0072); applied after the sleep overlay, so asleep
    // on
    // a good day is a quarter of the trader's risk.
    DisciplineSettings inForce = goodDay && !goodDayStop ? DisciplineRules.halfSize(s) : s;
    DisciplineState state =
        reasons.isEmpty() ? DisciplineState.ACTIVE : reasons.keySet().iterator().next();
    List<String> texts = new ArrayList<>();
    reasons.values().forEach(r -> texts.add(r.text()));
    Instant until = reasons.isEmpty() ? null : reasons.get(state).until();
    var meters =
        new DisciplineStatus.Meters(
            equity,
            pnlToday,
            lossLimit,
            tradesToday,
            s.maxTradesPerDay(),
            open,
            s.maxOpenPositions(),
            streak,
            s.lossStreak(),
            cooldownUntil,
            blackout.map(EconomicEvent::title).orElse(null));
    return new DisciplineStatus(
        state,
        texts,
        until,
        meters,
        feed,
        profile.killedAt(),
        profile.resumeAt(),
        lastReset,
        nextReset,
        inForce,
        asleep,
        new DisciplineStatus.GoodDay(goodDayTarget, goodDay, s.goodDayStops()));
  }

  /**
   * Logs the first time today that a good day switches to half size (ADR-0072), so the half size
   * holds until midnight even if a later trade gives some of the gain back. Written at most once a
   * day, atomically, however many evaluations race (IR-18).
   */
  private void noteGoodDay(UUID user, DisciplineStatus status) {
    if (!status.goodDay().halfSize()
        || repository.hasEventSince(
            user, DisciplineEventType.GOOD_DAY_PROTECTED, status.lastReset())) {
      return;
    }
    Instant now = clock.instant();
    String detail =
        "Today's gain passed %s: the rest of the day's trades risk half as much (%s%% each)."
            .formatted(
                money(status.goodDay().target()),
                status.settings().riskPct().stripTrailingZeros().toPlainString());
    if (!repository.appendOnceSince(
        event(user, DisciplineEventType.GOOD_DAY_PROTECTED, "GOOD_DAY", detail, now),
        status.lastReset())) {
      log.debug("User {}: good day already recorded today", user);
      return;
    }
    log.info("User {}: good day protected, half size until midnight: {}", user, detail);
  }

  /**
   * The account's sleep status. If it cannot be read the account counts as awake: the trader's own
   * limits still apply, which are the normal ones, never looser.
   */
  private SleepStatus sleepStatus(UUID user) {
    try {
      return sleep.status(user);
    } catch (RuntimeException e) {
      log.warn("Sleep mode unavailable for user {}; using normal limits: {}", user, e.getMessage());
      return SleepStatus.awake(
          new SleepSettings(false, LocalTime.of(23, 30), LocalTime.of(7, 0), null, null), null);
    }
  }

  /**
   * Asks reconciliation whether the account matches the exchange. If the answer cannot be had, the
   * account is treated as in sync here; reconciliation itself raises the alarm.
   */
  private Optional<String> syncProblem(UUID user) {
    try {
      return sync.problem(user);
    } catch (RuntimeException e) {
      log.warn("Exchange sync status unavailable for user {}: {}", user, e.getMessage());
      return Optional.empty();
    }
  }

  /** Finds a high-impact event whose blackout window contains {@code now}. */
  private Optional<EconomicEvent> blackoutEvent(DisciplineSettings s, Instant now) {
    try {
      return calendar
          .highImpactBetween(
              now.minus(Duration.ofMinutes(s.blackoutAfterMinutes())),
              now.plus(Duration.ofMinutes(s.blackoutBeforeMinutes())))
          .stream()
          .findFirst();
    } catch (RuntimeException e) {
      log.warn("Event calendar unavailable; assuming no blackout: {}", e.getMessage());
      return Optional.empty();
    }
  }

  /** Writes the change of state once, through a compare-and-set on the profile. */
  private void record(DisciplineProfile profile, DisciplineStatus status) {
    if (status.state() == profile.lastState()) {
      return;
    }
    Instant now = clock.instant();
    if (repository.compareAndSetState(profile.userId(), profile.lastState(), status.state(), now)) {
      String reason = status.reasons().isEmpty() ? "All clear" : status.reasons().getFirst();
      repository.append(
          event(
              profile.userId(),
              DisciplineEventType.STATE_CHANGED,
              status.state().name(),
              reason,
              now));
      if (status.active()) {
        log.info("User {}: {} -> ACTIVE", profile.userId(), profile.lastState());
      } else {
        log.warn(
            "User {}: {} -> {}: {}", profile.userId(), profile.lastState(), status.state(), reason);
      }
    }
  }

  /** Builds an event row. */
  static DisciplineEvent event(
      UUID userId, DisciplineEventType type, String reason, String detail, Instant at) {
    return new DisciplineEvent(null, userId, type, reason, detail, at);
  }

  /** Formats an amount as dollars, for example {@code $300.00}. */
  static String money(BigDecimal amount) {
    return "$" + amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
  }

  /** One reason for a state and when it ends. */
  private record Reason(String text, Instant until) {}
}
