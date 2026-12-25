package ai.tradepilot.execution.awake;

/** Asks the operating system not to sleep. Behind an interface so the rules test without a Mac. */
public interface SleepBlocker {

  /**
   * @return whether this computer has a way to be kept awake
   */
  boolean supported();

  /**
   * Starts holding the computer awake; does nothing when already holding.
   *
   * @return whether it is held now
   */
  boolean hold();

  /** Lets the computer sleep again; does nothing when not holding. */
  void release();
}
