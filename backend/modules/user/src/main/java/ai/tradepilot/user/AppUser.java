package ai.tradepilot.user;

import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * A person who can sign in to TradePilot.
 *
 * <p><b>Table {@code app_user}</b> (Flyway V4, mapped by {@link JdbcUserRepository}). Why it
 * exists: Spring Security needs a place to look a user up at login and check the password hash, and
 * every later per-user feature (exchange keys, risk limits, trading mode) hangs off this id. It is
 * called {@code app_user} because {@code user} is a reserved word in PostgreSQL.
 *
 * @param id stable identifier, also the JWT {@code sub} claim
 * @param email login name, always lower-case
 * @param passwordHash encoded password from Spring Security's password encoder, never plain text
 * @param role what the user may do
 * @param status whether the user may sign in
 * @param createdAt when the account was created (UTC)
 */
public record AppUser(
    UUID id,
    String email,
    String passwordHash,
    UserRole role,
    UserStatus status,
    Instant createdAt) {

  /** Validates required fields and that the email is already normalised. */
  public AppUser {
    Objects.requireNonNull(id, "id");
    Objects.requireNonNull(email, "email");
    Objects.requireNonNull(passwordHash, "passwordHash");
    Objects.requireNonNull(role, "role");
    Objects.requireNonNull(status, "status");
    Objects.requireNonNull(createdAt, "createdAt");
    if (!email.equals(normaliseEmail(email))) {
      throw new IllegalArgumentException("email must be trimmed and lower-case");
    }
  }

  /** Returns true when the account may sign in or refresh tokens. */
  public boolean isActive() {
    return status == UserStatus.ACTIVE;
  }

  /**
   * Normalises an email for storage and lookup, so {@code Bob@Mail.com} and {@code bob@mail.com}
   * are the same account.
   *
   * @param email raw email as typed
   * @return trimmed, lower-case email
   */
  public static String normaliseEmail(String email) {
    return email.strip().toLowerCase(Locale.ROOT);
  }
}
