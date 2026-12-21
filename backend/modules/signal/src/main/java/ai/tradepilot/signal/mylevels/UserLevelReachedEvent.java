package ai.tradepilot.signal.mylevels;

import java.time.Instant;

/**
 * Published when the live price reaches one of the trader's chart levels (ADR-0111). The
 * notification module turns it into a Telegram alert; the level's last-reached time is stored.
 *
 * @param level the level, as it was before this touch
 * @param price the live price that reached it
 * @param fromBelow {@code true} when price rose into the level, {@code false} when it fell into it
 * @param at when
 */
public record UserLevelReachedEvent(UserLevel level, double price, boolean fromBelow, Instant at) {}
