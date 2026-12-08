package ai.tradepilot.risk.discipline;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * One account's discipline limits and kill-switch state.
 *
 * <p><b>Table {@code discipline_profile}</b> (Flyway V9). Why it exists: the limits that protect an
 * account from a bad day (daily loss, trade count, cooldown, risk, leverage, news pause, minimum
 * score) must survive restarts and be the same for every check, and the kill switch must stay on
 * until a resume takes effect. One row per user.
 *
 * @param userId account owner
 * @param settings limits in force now
 * @param killedAt when the kill switch was pressed; {@code null} when not killed
 * @param resumeAt when trading resumes after a kill (the next reset after the resume request);
 *     {@code null} until a resume is requested
 * @param lastState state last recorded, so each change is written to the event log once
 * @param updatedAt last change of this row
 */
public record DisciplineProfile(
    UUID userId,
    DisciplineSettings settings,
    Instant killedAt,
    Instant resumeAt,
    DisciplineState lastState,
    Instant updatedAt) {

  /** Requires the owner, settings and state. */
  public DisciplineProfile {
    Objects.requireNonNull(userId, "userId");
    Objects.requireNonNull(settings, "settings");
    Objects.requireNonNull(lastState, "lastState");
  }

  /**
   * Tells whether the kill switch holds at {@code now}.
   *
   * @param now current time
   * @return {@code true} while killed and no resume has taken effect
   */
  public boolean isKilled(Instant now) {
    return killedAt != null && (resumeAt == null || now.isBefore(resumeAt));
  }
}
