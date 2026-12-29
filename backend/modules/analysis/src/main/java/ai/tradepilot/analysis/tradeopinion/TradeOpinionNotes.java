package ai.tradepilot.analysis.tradeopinion;

import ai.tradepilot.analysis.judge.AiCallInfo;

/**
 * What the AI wrote about a trade a fixed rule took (ADR-0175).
 *
 * @param verdict whether it likes the trade
 * @param inFavour what speaks for the trade, one plain sentence
 * @param against what speaks against it, one plain sentence
 * @param watch the price or event that would settle it, one plain sentence
 * @param call the AI call's model and tokens, {@code null} when no call was made
 * @param unavailable why nothing was written ({@code null} when the notes are there)
 */
public record TradeOpinionNotes(
    TradeVerdict verdict,
    String inFavour,
    String against,
    String watch,
    AiCallInfo call,
    String unavailable) {

  /**
   * An opinion that could not be written.
   *
   * @param reason why, in plain words
   * @param call the failed call, or {@code null}
   * @return the notes
   */
  public static TradeOpinionNotes unavailable(String reason, AiCallInfo call) {
    return new TradeOpinionNotes(null, null, null, null, call, reason);
  }

  /** Returns {@code true} when the AI wrote the opinion. */
  public boolean written() {
    return unavailable == null;
  }
}
