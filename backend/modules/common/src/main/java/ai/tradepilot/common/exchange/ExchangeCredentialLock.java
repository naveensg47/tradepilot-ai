package ai.tradepilot.common.exchange;

/**
 * The one database lock that a change of the saved exchange key and a switch to exchange orders
 * both take (ADR-0057 amendment 1, IR-12).
 *
 * <p>Without it, a key change could read "paper, nothing open", and a switch to exchange orders
 * could commit in between, so the key would change under live trading. Both paths take this
 * transaction-scoped PostgreSQL advisory lock before they check and before they write, so one
 * always sees the other's result. The lock ends with the transaction, so a crash never leaves it
 * held.
 */
public final class ExchangeCredentialLock {

  /** Takes the lock until the current transaction ends; waits while another holds it. */
  public static final String TAKE_SQL =
      "SELECT pg_advisory_xact_lock(hashtext('tradepilot:exchange-credentials'))";

  /** Constants only. */
  private ExchangeCredentialLock() {}
}
