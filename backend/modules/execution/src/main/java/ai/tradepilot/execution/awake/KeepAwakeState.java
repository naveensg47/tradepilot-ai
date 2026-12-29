package ai.tradepilot.execution.awake;

/** Whether the app is keeping the computer awake. */
public enum KeepAwakeState {
  /** Held awake: it will not fall asleep by itself while the lid is open. */
  ON,
  /** The autopilot is stopped with nothing open, so the computer may sleep. */
  NOT_NEEDED,
  /** Switched off in the settings. */
  SWITCHED_OFF,
  /** Not a Mac (for example a server), so there is nothing to hold. */
  NOT_SUPPORTED,
  /** The Mac refused; it may fall asleep. Tried again at every check. */
  FAILED
}
