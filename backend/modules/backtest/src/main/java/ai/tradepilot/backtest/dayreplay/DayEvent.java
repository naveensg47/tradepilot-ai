package ai.tradepilot.backtest.dayreplay;

import java.time.Instant;
import java.util.Objects;

/**
 * One moment of the replayed day, for the timeline beside the chart and the chart markers.
 *
 * @param at when it happened
 * @param kind what happened
 * @param price the price it happened at, or {@code null}
 * @param text what happened in plain words
 * @param planId the plan it belongs to, or {@code null}
 * @param tradeId the trade it belongs to, or {@code null}
 */
public record DayEvent(
    Instant at, Kind kind, Double price, String text, Long planId, Long tradeId) {

  /** Requires the time, kind and text. */
  public DayEvent {
    Objects.requireNonNull(at, "at");
    Objects.requireNonNull(kind, "kind");
    Objects.requireNonNull(text, "text");
  }

  /** The kinds of moment, in the order they are shown when two happen at the same time. */
  public enum Kind {
    /** The AI armed a plan: a trigger price with its stop and targets. */
    PLAN,
    /** The live price reached a plan's trigger and it fired. */
    TRIGGER,
    /** A plan ended without firing: expired, replaced or its stop traded first. */
    PLAN_ENDED,
    /** A trade's entry filled. */
    ENTRY,
    /** A trade's entry was not filled in time and was cancelled. */
    ENTRY_MISSED,
    /** A trade reached target 1 or 2. */
    TARGET,
    /** A trade closed. */
    EXIT
  }
}
