package ai.tradepilot.journal.owntrades;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/** Stores the history files a trader uploaded, one per kind. */
public interface OwnTradeFileRepository {

  /**
   * Returns this trader's files.
   *
   * @param userId account id
   * @return content by kind; empty when nothing was uploaded
   */
  Map<HistoryFileKind, String> find(UUID userId);

  /**
   * Saves files, replacing earlier ones of the same kind. All or none are saved.
   *
   * @param userId account id
   * @param files content by kind
   * @param at upload time
   */
  void save(UUID userId, Map<HistoryFileKind, String> files, Instant at);

  /**
   * Deletes all files of this trader.
   *
   * @param userId account id
   */
  void delete(UUID userId);
}
