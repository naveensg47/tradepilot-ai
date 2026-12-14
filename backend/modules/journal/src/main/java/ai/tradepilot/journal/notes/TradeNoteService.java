package ai.tradepilot.journal.notes;

import java.time.Clock;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Writing and reading trade journal notes (ADR-0056). A note may be written on any of the account's
 * trades, open or closed; saving an empty note with no tags removes it.
 */
@Service
public class TradeNoteService {

  private static final Logger log = LoggerFactory.getLogger(TradeNoteService.class);

  /** Longest note, matching the database check. */
  public static final int MAX_NOTE = 1000;

  /** Most tags on one note. */
  public static final int MAX_TAGS = 5;

  /** Longest tag. */
  public static final int MAX_TAG = 24;

  private final TradeNoteRepository repository;
  private final Clock clock;

  /**
   * @param repository note storage
   * @param clock time source
   */
  public TradeNoteService(TradeNoteRepository repository, Clock clock) {
    this.repository = repository;
    this.clock = clock;
  }

  /** The trade does not exist or is not the caller's. */
  public static class UnknownTradeException extends RuntimeException {
    private static final long serialVersionUID = 1L;

    /** Creates the exception. */
    public UnknownTradeException() {
      super("No such trade");
    }
  }

  /**
   * Reads the note on a trade.
   *
   * @param userId account id
   * @param tradeId trade id
   * @return the note, or empty when there is none
   */
  public Optional<TradeNote> find(UUID userId, long tradeId) {
    return repository.find(userId, tradeId);
  }

  /**
   * Notes on several trades, for the Trades list.
   *
   * @param userId account id
   * @param tradeIds trade ids
   * @return notes that exist
   */
  public List<TradeNote> findAll(UUID userId, List<Long> tradeIds) {
    return repository.findAll(userId, tradeIds);
  }

  /**
   * Saves a note; an empty note without tags removes it.
   *
   * @param userId account id
   * @param tradeId trade id
   * @param text the note
   * @param tags labels; trimmed, lower-case, spaces become dashes, duplicates dropped
   * @return the saved note, or empty when it was removed
   * @throws UnknownTradeException when the trade is not the caller's
   * @throws IllegalArgumentException when the note or tags are too long or too many
   */
  public Optional<TradeNote> save(UUID userId, long tradeId, String text, List<String> tags) {
    if (!repository.ownsTrade(userId, tradeId)) {
      throw new UnknownTradeException();
    }
    String note = text == null ? "" : text.strip();
    List<String> clean = cleanTags(tags);
    if (note.length() > MAX_NOTE) {
      throw new IllegalArgumentException("A note can be at most " + MAX_NOTE + " characters.");
    }
    if (note.isEmpty() && clean.isEmpty()) {
      repository.delete(userId, tradeId);
      log.info("User {} removed the note on trade {}", userId, tradeId);
      return Optional.empty();
    }
    TradeNote saved = new TradeNote(tradeId, note, clean, clock.instant());
    repository.save(userId, saved);
    log.info("User {} saved a note on trade {} ({} tag(s))", userId, tradeId, clean.size());
    return Optional.of(saved);
  }

  /** Normalises tags: {@code " Late Entry "} becomes {@code late-entry}. */
  static List<String> cleanTags(List<String> tags) {
    if (tags == null) {
      return List.of();
    }
    LinkedHashSet<String> out = new LinkedHashSet<>();
    for (String tag : tags) {
      if (tag == null) {
        continue;
      }
      String t = tag.strip().toLowerCase(Locale.ROOT).replaceAll("\\s+", "-");
      if (t.isEmpty()) {
        continue;
      }
      if (t.length() > MAX_TAG) {
        throw new IllegalArgumentException("A tag can be at most " + MAX_TAG + " characters.");
      }
      out.add(t);
    }
    if (out.size() > MAX_TAGS) {
      throw new IllegalArgumentException("At most " + MAX_TAGS + " tags.");
    }
    return List.copyOf(out);
  }
}
