package ai.tradepilot.journal.trace;

import java.time.Instant;
import java.util.List;

/**
 * What became of one candle close (R11).
 *
 * @param decisionId the stored read of the close
 * @param symbol instrument
 * @param timeframe candle size, for example {@code 15m}
 * @param closedAt when the candle closed
 * @param decidedAt when the read was stored
 * @param readSeconds seconds from the close to the stored read (seeing the close plus reading it)
 * @param aiLatencyMs how long the AI took, or {@code null} when it was not asked
 * @param result {@code SIGNAL} or the skip reason code
 * @param detail the skip's plain detail, or {@code null}
 * @param paths every path that left this close: the read itself and each trade-map idea it armed
 */
public record CloseTrace(
    long decisionId,
    String symbol,
    String timeframe,
    Instant closedAt,
    Instant decidedAt,
    long readSeconds,
    Integer aiLatencyMs,
    String result,
    String detail,
    List<Path> paths) {

  /** Copies the list. */
  public CloseTrace {
    paths = List.copyOf(paths);
  }

  /**
   * One path from the close to where it ended.
   *
   * @param kind {@code READ} for the close's own read, {@code IDEA} for a trade-map idea it armed
   * @param ideaId the idea, or {@code null} for the read
   * @param stage where it ended
   * @param reason reason code or plain detail of that stage, or {@code null}
   * @param secondsFromClose seconds from the candle close to that stage, or {@code null} when
   *     unknown or still waiting
   */
  public record Path(
      String kind, Long ideaId, CloseStage stage, String reason, Long secondsFromClose) {}
}
