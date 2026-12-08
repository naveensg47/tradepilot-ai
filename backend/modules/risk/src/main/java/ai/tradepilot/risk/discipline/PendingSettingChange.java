package ai.tradepilot.risk.discipline;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * A loosening the user asked for, waiting for the next daily reset.
 *
 * <p><b>Table {@code pending_setting_change}</b> (Flyway V9). Why it exists: loosening a limit in
 * the moment is how a bad day becomes a blown account, so a looser value is stored here and only
 * applied at the next 00:00 reset. Settings › Discipline shows it with the time it applies. Rows
 * are kept after they apply or are cancelled, as an audit trail.
 *
 * @param id database id
 * @param userId account owner
 * @param setting which limit
 * @param oldValue value in force when requested
 * @param newValue requested looser value
 * @param requestedAt when the user asked
 * @param appliesAt the reset at which it takes effect
 */
public record PendingSettingChange(
    long id,
    UUID userId,
    DisciplineSetting setting,
    BigDecimal oldValue,
    BigDecimal newValue,
    Instant requestedAt,
    Instant appliesAt) {}
