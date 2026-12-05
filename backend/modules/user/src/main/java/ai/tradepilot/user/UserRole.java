package ai.tradepilot.user;

/** What a user may do. Becomes a Spring Security authority {@code ROLE_<name>}. */
public enum UserRole {
  /** A normal trader: their own data, signals and orders. */
  USER,
  /** Operator: platform settings and kill switch (later phases). */
  ADMIN
}
