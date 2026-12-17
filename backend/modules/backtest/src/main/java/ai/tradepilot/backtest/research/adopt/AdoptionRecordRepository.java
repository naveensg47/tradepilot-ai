package ai.tradepilot.backtest.research.adopt;

import java.util.List;
import java.util.UUID;

/** Append-only storage of the strategy adoption record (R14). */
public interface AdoptionRecordRepository {

  /**
   * Appends one line.
   *
   * @param userId account
   * @param record the line ({@code id} ignored)
   * @return the stored line
   */
  AdoptionRecord append(UUID userId, AdoptionRecord record);

  /**
   * The account's newest lines.
   *
   * @param userId account
   * @param limit most lines
   * @return newest first
   */
  List<AdoptionRecord> newest(UUID userId, int limit);
}
