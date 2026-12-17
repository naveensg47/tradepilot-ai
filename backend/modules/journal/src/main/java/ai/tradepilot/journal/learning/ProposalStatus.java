package ai.tradepilot.journal.learning;

/** Where a learning proposal version stands (R17). */
public enum ProposalStatus {
  /** Written, waiting for the trader's decision. */
  PROPOSED,
  /** The trader agreed; they make the change themselves. Nothing is applied automatically. */
  ACCEPTED,
  /** The trader decided against it. */
  REJECTED,
  /** The trader took it back. */
  WITHDRAWN,
  /** A newer version replaced it. */
  SUPERSEDED;

  /**
   * @return {@code true} for a decision the trader can give to a waiting proposal
   */
  public boolean isDecision() {
    return this == ACCEPTED || this == REJECTED || this == WITHDRAWN;
  }
}
