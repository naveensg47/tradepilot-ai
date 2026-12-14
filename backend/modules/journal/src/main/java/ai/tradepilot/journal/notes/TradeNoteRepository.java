package ai.tradepilot.journal.notes;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Storage for {@link TradeNote}. Every call is scoped to one account. */
public interface TradeNoteRepository {

  /**
   * Whether a trade belongs to an account, so nobody can note someone else's trade.
   *
   * @param userId account id
   * @param tradeId trade id
   * @return true when it is theirs
   */
  boolean ownsTrade(UUID userId, long tradeId);

  /**
   * Reads one note.
   *
   * @param userId account id
   * @param tradeId trade id
   * @return the note, or empty
   */
  Optional<TradeNote> find(UUID userId, long tradeId);

  /**
   * Notes on many trades at once, for the Trades list.
   *
   * @param userId account id
   * @param tradeIds trade ids
   * @return the notes that exist
   */
  List<TradeNote> findAll(UUID userId, List<Long> tradeIds);

  /**
   * Creates or replaces a note.
   *
   * @param userId account id
   * @param note the note
   */
  void save(UUID userId, TradeNote note);

  /**
   * Removes a note.
   *
   * @param userId account id
   * @param tradeId trade id
   */
  void delete(UUID userId, long tradeId);

  /**
   * Notes changed since a time, newest first.
   *
   * @param userId account id
   * @param since start
   * @param limit most rows
   * @return the notes
   */
  List<TradeNote> changedSince(UUID userId, Instant since, int limit);
}
