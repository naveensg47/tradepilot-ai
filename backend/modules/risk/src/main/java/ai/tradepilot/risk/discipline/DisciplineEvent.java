package ai.tradepilot.risk.discipline;

import java.time.Instant;
import java.util.UUID;

/**
 * One entry of the discipline audit log.
 *
 * <p><b>Table {@code discipline_event}</b> (Flyway V9). Why it exists: every lockout, cooldown,
 * pause, kill, resume and settings change is written here, append-only, so the user can see why
 * trading stopped, the daily debrief (Phase 3) can explain the day, and the go-live gate (Phase 5)
 * can prove that no rule was ever broken.
 *
 * @param id database id, {@code null} before it is saved
 * @param userId account, {@code null} for a platform-wide event
 * @param type what happened
 * @param reason short code, for example a state name or a setting key
 * @param detail plain-language explanation
 * @param occurredAt when it happened
 */
public record DisciplineEvent(
    Long id,
    UUID userId,
    DisciplineEventType type,
    String reason,
    String detail,
    Instant occurredAt) {}
