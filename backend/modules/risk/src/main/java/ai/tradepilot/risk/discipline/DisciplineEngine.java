package ai.tradepilot.risk.discipline;

import ai.tradepilot.context.calendar.EconomicEvent;
import ai.tradepilot.context.calendar.EventCalendar;
import ai.tradepilot.marketdata.health.FeedHealth;
import ai.tradepilot.marketdata.health.LatencyWatchdog;
import ai.tradepilot.risk.quiet.HolidayStatus;
import ai.tradepilot.risk.quiet.QuietMarkets;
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
import org.springframework.beans.factory.annotation.Autowired;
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
 *       (ADR-0072); a reached loss limit or good day holds until the next daily reset even if the
 *       numbers change, while the day's trades count again when an entry ends without filling
 *       (ADR-0053);
 *   <li><b>PAUSED</b>: the latency watchdog reports late, missing or untrustworthy prices;
 *   <li><b>BLACKOUT</b>: a high-impact event is within the configured window;
 *   <li><b>COOLDOWN</b>: the newest closed trades are a losing streak and the break has not ended.
 * </ol>
 *
 * <p>A good day the trader chose to keep trading after (ADR-0072) is not a state: the rest of the
 * day's trades risk half as much, shown in {@link DisciplineStatus#goodDay()}. Recovery mode after
 * a fall from the best balance (ADR-0110) is not a state either: new trades risk half as much until
 * half of the fall is won back, shown in {@link DisciplineStatus#drawdown()}. A thin market holiday
 * halves the risk too (ADR-0119), shown in {@link DisciplineStatus#holiday()}.
 *
 * <p>Each change of state is written once to {@code discipline_event} (compare-and-set on the
 * profile's last state). A scheduled pass evaluates every account every 15 s, so trips and resets
 * are recorded even when nobody has the app open, and due pending loosening changes are applied.
 */
@Service
public class DisciplineEngine {

  private static final Logger log = LoggerFactory.getLogger(DisciplineEngine.class);

  /**
   * Ends the explanation of a day locked only because its trades are used. The stored event is
   * recognised by it, because such a lock opens again when one of those entries never fills.
   */
  static final String TRADES_USED = "trades for today are used. Trading restarts at midnight.";

  private final DisciplineRepository repository;
  private final TradeLedger ledger;
  private final EventCalendar calendar;
  private final LatencyWatchdog watchdog;
  private final ExchangeSyncStatus sync;
  private final SleepMode sleep;
  private final DisciplineProperties properties;
  private final Clock clock;
  private final QuietMarkets quiet;

  /**
   * An engine without the holiday guard, as before ADR-0119. For tests.
   *
   * @param repository profiles, pending changes and events
   * @param ledger trades taken
   * @param calendar high-impact events
   * @param watchdog feed latency
   * @param sync whether the account matches the exchange
   * @param sleep whether the trader is asleep or away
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
    this(repository, ledger, calendar, watchdog, sync, sleep, properties, clock, null);
  }

  /**
   * @param repository profiles, pending changes and events
   * @param ledger trades taken
   * @param calendar high-impact events
   * @param watchdog feed latency
   * @param sync whether the account matches the exchange (Phase 2c reconciliation)
   * @param sleep whether the trader is asleep or away (safer limits, ADR-0052)
   * @param properties reset zone and freshness rules
   * @param clock time source
   * @param quiet the holiday guard (ADR-0119), or {@code null}
   */
  @Autowired
  public DisciplineEngine(
      DisciplineRepository repository,
      TradeLedger ledger,
      EventCalendar calendar,
      LatencyWatchdog watchdog,
      ExchangeSyncStatus sync,
      SleepMode sleep,
      DisciplineProperties properties,
      Clock clock,
      QuietMarkets quiet) {
    this.quiet = quiet;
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
    // Asked before computing: a balance read meanwhile must not make an estimate look real.
    boolean equityKnown = ledger.equityKnown(userId);
    DisciplineStatus status = compute(profile, clock.instant());
    record(profile, status);
    if (equityKnown) {
      noteGoodDay(profile.userId(), status);
      noteRecovery(profile.userId(), status);
    } else {
      log.debug("User {}: balance not read yet, good day and Recovery mode unchanged", userId);
    }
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
    DrawdownBrake.Drawdown drawdown = drawdown(user, s, now);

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
    // Stays locked: the loss limit was reached at some moment today, or the day was locked for
    // another reason than its number of trades. The lowest point is read as well, because a loss
    // limit reached while the day was already locked for its trades writes no event of its own.
    boolean lockedEarlier =
        DisciplineRules.lossLimitHit(ledger.lowestRealizedPnlSince(user, lastReset), lossLimit)
            || repository.enteredStateSince(
                user, DisciplineState.LOCKED_FOR_DAY, lastReset, TRADES_USED);
    boolean tradesUsed = DisciplineRules.tradesUsed(tradesToday, s);
    if (lossHit || tradesUsed || goodDayStop || lockedEarlier) {
      String why =
          lossHit
              ? "Today's loss reached your limit of %s. Trading restarts at midnight."
                  .formatted(money(lossLimit))
              : tradesUsed
                  ? "All %d %s".formatted(s.maxTradesPerDay(), TRADES_USED)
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

    // Recovery mode (ADR-0110) and a good day kept trading (ADR-0072) each halve the risk; both
    // come after the sleep overlay, so the safer limits stack rather than replace each other.
    DisciplineSettings inForce = drawdown.recovering() ? DisciplineRules.halfSize(s) : s;
    boolean goodDayHalf = goodDay && !goodDayStop;
    inForce = goodDayHalf ? DisciplineRules.halfSize(inForce) : inForce;
    HolidayStatus holiday = quiet == null ? null : quiet.holidayAt(now).orElse(null);
    boolean holidayHalf = holiday != null && holiday.halfSize();
    inForce = holidayHalf ? DisciplineRules.halfSize(inForce) : inForce;
    // The same halves as a share, so they also shrink trades that risk less than the setting
    // (ADR-0127).
    int halvings =
        (asleep.asleep() ? 1 : 0)
            + (drawdown.recovering() ? 1 : 0)
            + (goodDayHalf ? 1 : 0)
            + (holidayHalf ? 1 : 0);
    SizeCut sizeCut = SizeCut.halvedBy(halvings, profile.settings().riskPct());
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
        new DisciplineStatus.GoodDay(goodDayTarget, goodDay, s.goodDayStops()),
        drawdown,
        holiday,
        sizeCut);
  }

  /**
   * Where the account stands against its best balance (ADR-0110), from the current mode's trades
   * closed in the {@link DrawdownBrake#LOOKBACK}. If the ledger cannot be read the brake counts as
   * off for this evaluation; the trader's other limits still apply.
   */
  private DrawdownBrake.Drawdown drawdown(UUID user, DisciplineSettings s, Instant now) {
    if (s.drawdownBrakePct().signum() <= 0) {
      return DrawdownBrake.Drawdown.OFF;
    }
    try {
      return DrawdownBrake.evaluate(
          ledger.closedPnlsSince(user, now.minus(DrawdownBrake.LOOKBACK)),
          ledger.equityAt(user, now),
          s.drawdownBrakePct());
    } catch (RuntimeException e) {
      log.warn("Drawdown brake unavailable for user {}: {}", user, e.getMessage());
      return DrawdownBrake.Drawdown.OFF;
    }
  }

  /**
   * Logs Recovery mode starting and ending (ADR-0110), once each, so alerts and the history show
   * them. Racing evaluations write each switch once.
   */
  private void noteRecovery(UUID user, DisciplineStatus status) {
    DrawdownBrake.Drawdown d = status.drawdown();
    if (!d.on()) {
      if (status.settings().drawdownBrakePct().signum() > 0) {
        // On but the ledger could not be read: change nothing until it can.
        return;
      }
      // Turned off: end a Recovery mode that was running, if any.
      appendRecovery(user, DisciplineEventType.RECOVERY_MODE_OFF, "Drawdown brake turned off.");
      return;
    }
    if (d.recovering()) {
      appendRecovery(
          user,
          DisciplineEventType.RECOVERY_MODE_ON,
          ("The balance is %s%% below its best (%s). New trades risk half as much until it is back"
                  + " to %s.")
              .formatted(d.fallPct().toPlainString(), money(d.peak()), money(d.recoverAt())));
    } else {
      appendRecovery(
          user,
          DisciplineEventType.RECOVERY_MODE_OFF,
          "Half of the fall is won back (balance %s). Full size is back."
              .formatted(money(d.balance())));
    }
  }

  /** Writes one Recovery mode switch, if it changes anything. */
  private void appendRecovery(UUID user, DisciplineEventType type, String detail) {
    boolean written =
        repository.appendSwitch(
            event(user, type, "RECOVERY_MODE", detail, clock.instant()),
            DisciplineEventType.RECOVERY_MODE_ON,
            DisciplineEventType.RECOVERY_MODE_OFF);
    if (!written) {
      return;
    }
    if (type == DisciplineEventType.RECOVERY_MODE_ON) {
      log.warn("User {}: Recovery mode on: {}", user, detail);
    } else {
      log.info("User {}: Recovery mode off: {}", user, detail);
    }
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
        "Today's gain passed %s: the rest of the day's trades risk half as much."
            .formatted(money(status.goodDay().target()));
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
