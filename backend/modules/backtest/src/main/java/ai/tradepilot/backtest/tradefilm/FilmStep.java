package ai.tradepilot.backtest.tradefilm;

import java.time.Instant;
import java.util.Objects;

/**
 * One moment of a trade film.
 *
 * @param at when it happened
 * @param kind what it was
 * @param code detail of the kind: the audit step ({@code STOP_MOVED}), the direction of a read
 *     ({@code LONG}, {@code SHORT} or {@code NONE}) or the verdict of a second look or opinion;
 *     {@code null} when there is none
 * @param text the words stored at the time
 */
public record FilmStep(Instant at, Kind kind, String code, String text) {

  /** Where the words come from. */
  public enum Kind {
    /** The AI read the market. */
    READ,
    /** The AI planned this trade and waited for its price. */
    PLAN,
    /** A strategy or fixed rule found the trade, without the AI. */
    RULE,
    /** The AI looked once more just before the entry (ADR-0134). */
    SECOND_LOOK,
    /** What the AI thought of a rule's trade (ADR-0175). */
    OPINION,
    /** A step of the trade itself, from its audit log. */
    TRADE,
    /** What was learned afterwards (ADR-0135). */
    REVIEW
  }

  /** Requires what every step has. */
  public FilmStep {
    Objects.requireNonNull(at, "at");
    Objects.requireNonNull(kind, "kind");
    text = text == null ? "" : text.strip();
  }
}
