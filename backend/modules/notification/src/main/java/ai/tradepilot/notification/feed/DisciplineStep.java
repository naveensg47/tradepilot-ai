package ai.tradepilot.notification.feed;

import java.time.Instant;

/**
 * One row of {@code discipline_event} that may deserve an alert.
 *
 * @param id row id, the feed's cursor
 * @param type event kind, for example {@code KILL} or {@code STATE_CHANGED}
 * @param reason for {@code STATE_CHANGED} the new state's name
 * @param detail plain-language explanation
 * @param previousState for {@code STATE_CHANGED} the state before, {@code null} when none
 * @param at when it happened
 */
public record DisciplineStep(
    long id, String type, String reason, String detail, String previousState, Instant at) {}
