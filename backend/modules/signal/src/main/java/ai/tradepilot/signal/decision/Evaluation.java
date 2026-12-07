package ai.tradepilot.signal.decision;

/** Result of applying the signal rules to an AI verdict: a plan, or a skip with its reason. */
public sealed interface Evaluation {

  /**
   * The setup passed every rule.
   *
   * @param signal the trade plan
   */
  record Accepted(TradeSignal signal) implements Evaluation {}

  /**
   * The setup failed a rule.
   *
   * @param reason which rule
   * @param detail the numbers behind it, in words
   */
  record Rejected(SkipReason reason, String detail) implements Evaluation {}
}
