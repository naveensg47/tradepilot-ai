package ai.tradepilot.api.journal;

import ai.tradepilot.journal.owntrades.OwnTradesReport;
import ai.tradepilot.journal.owntrades.OwnTradesService;
import ai.tradepilot.journal.owntrades.RulesReplay;
import ai.tradepilot.risk.discipline.DisciplineEngine;
import java.security.Principal;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Analysis of the trader's own trades from Delta's history files (ADR-0160). Everything is for the
 * signed-in user only; no path or parameter names another account.
 */
@RestController
@RequestMapping("/api/v1/journal/own-trades")
public class OwnTradesController {

  private final OwnTradesService ownTrades;
  private final DisciplineEngine discipline;

  /**
   * @param ownTrades uploads and reports
   * @param discipline the trader's limits; only read
   */
  public OwnTradesController(OwnTradesService ownTrades, DisciplineEngine discipline) {
    this.ownTrades = ownTrades;
    this.discipline = discipline;
  }

  /**
   * An upload.
   *
   * @param files the text of one to three CSV files, in any order; their names are not needed
   */
  public record UploadRequest(List<String> files) {}

  /**
   * The report on files uploaded earlier.
   *
   * @param principal signed-in user
   * @return the report, or 204 when nothing was uploaded
   */
  @GetMapping
  public ResponseEntity<OwnTradesReport> report(Principal principal) {
    return ownTrades
        .report(user(principal))
        .map(ResponseEntity::ok)
        .orElseGet(() -> ResponseEntity.noContent().build());
  }

  /**
   * Uploads files; a file of a kind that is already here replaces it.
   *
   * @param principal signed-in user
   * @param body the files
   * @return the new report, or 400 with what is wrong with the files
   */
  @PostMapping
  public OwnTradesReport upload(Principal principal, @RequestBody UploadRequest body) {
    try {
      return ownTrades.upload(user(principal), body.files());
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage(), e);
    }
  }

  /**
   * The uploaded trades with the app's limits kept, at the trader's settings of now (ADR-0161).
   *
   * @param principal signed-in user
   * @return actual against "with the rules"; 204 without files, 400 when a file is missing for it
   */
  @GetMapping("/with-rules")
  public ResponseEntity<RulesReplay> withRules(Principal principal) {
    UUID user = user(principal);
    try {
      return ownTrades
          .withRules(user, discipline.profile(user).settings())
          .map(ResponseEntity::ok)
          .orElseGet(() -> ResponseEntity.noContent().build());
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage(), e);
    }
  }

  /**
   * Deletes the uploaded files.
   *
   * @param principal signed-in user
   */
  @DeleteMapping
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void delete(Principal principal) {
    ownTrades.delete(user(principal));
  }

  /** The signed-in user's id. */
  private static UUID user(Principal principal) {
    try {
      return UUID.fromString(principal.getName());
    } catch (RuntimeException e) {
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign in again");
    }
  }
}
