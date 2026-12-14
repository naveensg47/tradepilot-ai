package ai.tradepilot.api.journal;

import ai.tradepilot.journal.notes.TradeNote;
import ai.tradepilot.journal.notes.TradeNoteService;
import java.security.Principal;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Trade journal (Phase 5, ADR-0056): the trader's note and tags on a trade. Notes are read by the
 * nightly review, so writing "stopped by a news spike" teaches the AI.
 */
@RestController
@RequestMapping("/api/v1/journal")
public class TradeNotesController {

  /** Most trades asked about in one list call (the Trades page shows up to 200). */
  private static final int MAX_IDS = 200;

  private final TradeNoteService notes;

  /**
   * @param notes trade note use cases
   */
  public TradeNotesController(TradeNoteService notes) {
    this.notes = notes;
  }

  /**
   * Request body for saving a note.
   *
   * @param note the trader's words; empty with no tags removes the note
   * @param tags short labels
   */
  public record NoteRequest(String note, List<String> tags) {}

  /**
   * The note on one trade.
   *
   * @param principal signed-in user
   * @param id trade id
   * @return the note, or 204 when there is none
   */
  @GetMapping("/trades/{id}/note")
  public ResponseEntity<TradeNote> note(Principal principal, @PathVariable long id) {
    return notes
        .find(user(principal), id)
        .map(ResponseEntity::ok)
        .orElseGet(() -> ResponseEntity.noContent().build());
  }

  /**
   * Notes on several trades.
   *
   * @param principal signed-in user
   * @param tradeIds trade ids, comma separated
   * @return the notes that exist
   */
  @GetMapping("/notes")
  public List<TradeNote> notes(Principal principal, @RequestParam List<Long> tradeIds) {
    if (tradeIds.size() > MAX_IDS) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "At most " + MAX_IDS + " trades");
    }
    return notes.findAll(user(principal), tradeIds);
  }

  /**
   * Saves or removes the note on a trade.
   *
   * @param principal signed-in user
   * @param id trade id
   * @param body note and tags
   * @return the saved note, or 204 when it was removed
   * @throws ResponseStatusException 404 for someone else's or an unknown trade, 400 when too long
   */
  @PutMapping("/trades/{id}/note")
  public ResponseEntity<TradeNote> save(
      Principal principal, @PathVariable long id, @RequestBody NoteRequest body) {
    try {
      return notes
          .save(user(principal), id, body.note(), body.tags())
          .map(ResponseEntity::ok)
          .orElseGet(() -> ResponseEntity.noContent().build());
    } catch (TradeNoteService.UnknownTradeException e) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, e.getMessage());
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    }
  }

  /** The signed-in user's id (the JWT subject). */
  private static UUID user(Principal principal) {
    try {
      return UUID.fromString(principal.getName());
    } catch (RuntimeException e) {
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign in again");
    }
  }
}
