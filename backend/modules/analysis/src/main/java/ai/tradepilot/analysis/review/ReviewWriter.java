package ai.tradepilot.analysis.review;

/**
 * Port: writes the lessons and summary of one day's trading from the facts of that day (ADR-0043).
 * The Claude adapter makes one AI call; any failure is returned as {@link ReviewNotes#unavailable},
 * never thrown, so the nightly review still stores the day's numbers.
 */
public interface ReviewWriter {

  /**
   * Reads the day's facts and writes the lessons.
   *
   * @param facts the day's calls, results and skip reasons, as plain text
   * @return the notes, or why none could be written
   */
  ReviewNotes write(String facts);
}
