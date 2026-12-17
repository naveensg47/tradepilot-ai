package ai.tradepilot.signal.afternews;

/** What price did after the news spike (ADR-0078). */
public enum AfterNewsKind {
  /** A strong close beyond the spike's far end, in the spike's direction: the second leg. */
  FOLLOW_THROUGH,
  /** A strong close back beyond where the spike started: the news move was given back. */
  REVERSAL
}
