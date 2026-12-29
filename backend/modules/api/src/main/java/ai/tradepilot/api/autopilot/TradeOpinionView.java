package ai.tradepilot.api.autopilot;

import ai.tradepilot.analysis.tradeopinion.TradeOpinionNotes;
import ai.tradepilot.analysis.tradeopinion.TradeVerdict;
import ai.tradepilot.signal.tradeopinion.TradeOpinion;
import java.time.Instant;

/**
 * The AI's opinion on a trade a fixed rule took (ADR-0175).
 *
 * @param waiting whether the AI will still be asked (again)
 * @param givenAt when it was asked last, or {@code null} when never
 * @param verdict whether it likes the trade, or {@code null} without an opinion
 * @param inFavour what speaks for the trade, or {@code null}
 * @param against what speaks against it, or {@code null}
 * @param watch what will show whether it works, or {@code null}
 * @param unavailable why the AI could not answer, or {@code null}
 */
public record TradeOpinionView(
    boolean waiting,
    Instant givenAt,
    TradeVerdict verdict,
    String inFavour,
    String against,
    String watch,
    String unavailable) {

  /** Builds the view; {@code opinion} is {@code null} when the AI was not asked. */
  static TradeOpinionView from(TradeOpinion opinion, boolean waiting) {
    if (opinion == null) {
      return new TradeOpinionView(waiting, null, null, null, null, null, null);
    }
    TradeOpinionNotes n = opinion.notes();
    return new TradeOpinionView(
        waiting,
        opinion.givenAt(),
        n.verdict(),
        n.inFavour(),
        n.against(),
        n.watch(),
        n.unavailable());
  }
}
