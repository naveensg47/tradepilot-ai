package ai.tradepilot.user.auth;

import java.time.Duration;

/**
 * An authentication request was refused. The {@link Reason} decides the HTTP status; messages are
 * deliberately vague towards the client (for example, "wrong email" and "wrong password" look the
 * same) so an attacker learns nothing about which accounts exist.
 */
public class AuthException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  /** Why the request was refused. */
  public enum Reason {
    /** Unknown email, wrong password or disabled account. */
    INVALID_CREDENTIALS,
    /** Too many failed logins for this email; see {@link #retryAfter()}. */
    LOGIN_LOCKED,
    /** Refresh token unknown, expired, revoked or reused. */
    INVALID_REFRESH_TOKEN,
    /** Self sign-up is switched off on this instance. */
    SIGNUP_DISABLED,
    /** An account with this email already exists. */
    EMAIL_TAKEN,
    /** Password does not meet the policy. */
    WEAK_PASSWORD
  }

  private final Reason reason;
  private final transient Duration retryAfter;

  /**
   * @param reason why the request was refused
   * @param message client-safe description
   */
  public AuthException(Reason reason, String message) {
    this(reason, message, null);
  }

  /**
   * @param reason why the request was refused
   * @param message client-safe description
   * @param retryAfter how long until a retry can succeed, or null
   */
  public AuthException(Reason reason, String message, Duration retryAfter) {
    super(message);
    this.reason = reason;
    this.retryAfter = retryAfter;
  }

  /** Returns why the request was refused. */
  public Reason reason() {
    return reason;
  }

  /** Returns how long until a retry can succeed, or null when not applicable. */
  public Duration retryAfter() {
    return retryAfter;
  }
}
