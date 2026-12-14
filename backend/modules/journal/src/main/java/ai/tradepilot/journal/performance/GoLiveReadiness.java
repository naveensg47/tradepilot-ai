package ai.tradepilot.journal.performance;

import java.time.Instant;
import java.util.List;

/**
 * Whether the autopilot has earned real money yet, check by check.
 *
 * @param ready true only when every measured check passes
 * @param tradingSince when the first testnet trade was opened, or null
 * @param checks each check with its result and the numbers behind it
 */
public record GoLiveReadiness(boolean ready, Instant tradingSince, List<Check> checks) {

  /** Result of one check. */
  public enum Result {
    /** Meets the threshold. */
    PASS,
    /** Does not meet it yet. */
    NOT_YET,
    /** Cannot be measured in the way this app trades; shown, not counted. */
    NOT_MEASURED
  }

  /**
   * One check.
   *
   * @param key stable id for the UI ({@code TIME}, {@code SAMPLE}, ...)
   * @param title short plain-language name
   * @param result pass, not yet, or not measured
   * @param detail the numbers, in plain words
   */
  public record Check(String key, String title, Result result, String detail) {}
}
