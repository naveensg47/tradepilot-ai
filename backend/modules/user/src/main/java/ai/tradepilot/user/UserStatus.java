package ai.tradepilot.user;

/** Whether an account may sign in. */
public enum UserStatus {
  /** Normal account. */
  ACTIVE,
  /** Blocked by an operator: login and token refresh are refused. */
  DISABLED
}
