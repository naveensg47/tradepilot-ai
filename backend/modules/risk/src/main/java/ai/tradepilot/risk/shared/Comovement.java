package ai.tradepilot.risk.shared;

import java.util.OptionalDouble;

/** Port: how closely two markets have moved together lately (ADR-0061). */
public interface Comovement {

  /**
   * The correlation of the two markets' recent hourly moves.
   *
   * @param a one instrument
   * @param b the other
   * @return -1 (opposite) to 1 (together), or empty when there is too little data
   */
  OptionalDouble correlation(String a, String b);
}
