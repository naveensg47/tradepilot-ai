package ai.tradepilot.risk.discipline;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Storage of discipline profiles, pending loosening changes and the discipline event log. */
public interface DisciplineRepository {

  /**
   * Creates a profile with default limits for every active user that has none yet (Phase 2 has one
   * owner account; Phase 4 creates the profile at sign-up).
   *
   * @param defaults limits for new profiles
   * @param now creation time
   * @return number of profiles created
   */
  int ensureProfiles(DisciplineSettings defaults, Instant now);

  /**
   * Loads one profile, creating it with defaults when missing.
   *
   * @param userId account owner
   * @param defaults limits for a new profile
   * @param now creation time
   * @return the profile
   */
  DisciplineProfile loadOrCreate(UUID userId, DisciplineSettings defaults, Instant now);

  /** Returns every profile. */
  List<DisciplineProfile> findAll();

  /**
   * Stores one setting value.
   *
   * @param userId account owner
   * @param setting which limit
   * @param value new value
   * @param now change time
   */
  void updateSetting(UUID userId, DisciplineSetting setting, BigDecimal value, Instant now);

  /**
   * Records a kill: sets the kill time and clears any requested resume.
   *
   * @param userId account owner
   * @param now kill time
   */
  void markKilled(UUID userId, Instant now);

  /**
   * Records when trading resumes after a kill.
   *
   * @param userId account owner
   * @param resumeAt the reset at which trading resumes
   * @param now change time
   */
  void setResumeAt(UUID userId, Instant resumeAt, Instant now);

  /**
   * Clears the kill after the resume took effect.
   *
   * @param userId account owner
   * @param now change time
   */
  void clearKill(UUID userId, Instant now);

  /**
   * Moves the recorded state, only if it still equals {@code expected} (so two threads never record
   * the same change twice).
   *
   * @param userId account owner
   * @param expected state the caller saw
   * @param next new state
   * @param now change time
   * @return {@code true} if this call made the change
   */
  boolean compareAndSetState(
      UUID userId, DisciplineState expected, DisciplineState next, Instant now);

  /**
   * Lists the waiting loosening changes of one account.
   *
   * @param userId account owner
   * @return pending changes, oldest first
   */
  List<PendingSettingChange> findPending(UUID userId);

  /**
   * Stores a waiting loosening; an older one for the same setting must be cancelled first.
   *
   * @param change the change (id ignored)
   */
  void insertPending(PendingSettingChange change);

  /**
   * Marks a pending change applied or cancelled.
   *
   * @param id change id
   * @param applied {@code true} for applied, {@code false} for cancelled
   * @param now resolution time
   */
  void resolvePending(long id, boolean applied, Instant now);

  /**
   * Appends to the event log.
   *
   * @param event the event (id ignored)
   */
  void append(DisciplineEvent event);

  /**
   * Appends an event unless the account already has one of the same type since {@code since}, as
   * one atomic step (IR-18): two evaluations racing (the scheduler and a pre-trade check, or two
   * instances) write it once.
   *
   * @param event the event (id ignored)
   * @param since lower bound of the "already there" check, typically the daily reset
   * @return {@code true} when this call wrote it
   */
  boolean appendOnceSince(DisciplineEvent event, Instant since);

  /**
   * Appends an on or off event only when it changes the account's newest event of the pair, as one
   * atomic step (ADR-0110): "on" is written when the newest of the two is not already "on", and
   * "off" only right after an "on". Racing evaluations write each switch once.
   *
   * @param event the event to write, of type {@code on} or {@code off} (id ignored)
   * @param on the type that switches the mode on
   * @param off the type that switches it off
   * @return {@code true} when this call wrote it
   */
  boolean appendSwitch(DisciplineEvent event, DisciplineEventType on, DisciplineEventType off);

  /**
   * Tells whether an account recorded a state change into {@code state} since {@code since}.
   *
   * @param userId account owner
   * @param state state entered
   * @param since lower bound
   * @param exceptWhy changes whose explanation ends with this text do not count
   * @return {@code true} if such an event exists
   */
  boolean enteredStateSince(UUID userId, DisciplineState state, Instant since, String exceptWhy);

  /**
   * Tells whether an account logged an event of one type since {@code since} (ADR-0072).
   *
   * @param userId account owner
   * @param type event type
   * @param since lower bound
   * @return {@code true} if such an event exists
   */
  boolean hasEventSince(UUID userId, DisciplineEventType type, Instant since);

  /**
   * Lists the newest events of one account, including platform-wide ones.
   *
   * @param userId account owner
   * @param limit maximum rows
   * @return events, newest first
   */
  List<DisciplineEvent> recentEvents(UUID userId, int limit);

  /**
   * Finds a profile without creating it.
   *
   * @param userId account owner
   * @return the profile, or empty
   */
  Optional<DisciplineProfile> find(UUID userId);
}
