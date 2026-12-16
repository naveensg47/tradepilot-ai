package ai.tradepilot.signal.openingbell;

/** What price did after an opening range was marked (ADR-0074). */
public enum OpeningBellKind {
  /** A strong 5 minute close beyond the range: trade with it. */
  BREAKOUT,
  /** Price poked beyond the range, then closed back inside: trade the other way. */
  FAKEOUT
}
