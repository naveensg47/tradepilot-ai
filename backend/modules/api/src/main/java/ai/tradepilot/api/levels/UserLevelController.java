package ai.tradepilot.api.levels;

import ai.tradepilot.api.insights.OwnerOnly;
import ai.tradepilot.common.exchange.ExchangeOwner;
import ai.tradepilot.signal.mylevels.UserLevel;
import ai.tradepilot.signal.mylevels.UserLevelService;
import java.math.BigDecimal;
import java.security.Principal;
import java.time.Instant;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * The trader's own chart levels (ADR-0111): list, draw, move and remove. They steer the AI that
 * trades the owner's key, so only the exchange owner's account may use them (ADR-0071).
 */
@RestController
@RequestMapping("/api/v1/levels")
public class UserLevelController {

  private final UserLevelService levels;
  private final ExchangeOwner owner;

  /**
   * @param levels stores the levels and keeps the price watcher in step
   * @param owner the only account allowed here
   */
  public UserLevelController(UserLevelService levels, ExchangeOwner owner) {
    this.levels = levels;
    this.owner = owner;
  }

  /**
   * The trader's levels, on one instrument or all.
   *
   * @param symbol instrument, optional
   * @param principal the signed-in account, which must be the exchange owner
   * @return the levels by instrument then price
   */
  @GetMapping
  public List<LevelView> list(@RequestParam(required = false) String symbol, Principal principal) {
    return levels.list(user(principal), symbol).stream().map(LevelView::from).toList();
  }

  /**
   * Draws a level.
   *
   * @param body instrument, price and optional label
   * @param principal the signed-in account, which must be the exchange owner
   * @return the stored level, 201
   * @throws ResponseStatusException 400 for a bad instrument, price or label, or too many levels
   */
  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public LevelView add(@RequestBody NewLevel body, Principal principal) {
    UUID user = user(principal);
    if (body == null) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "symbol and price are required");
    }
    try {
      return LevelView.from(levels.add(user, body.symbol(), body.price(), body.note()));
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    }
  }

  /**
   * Moves or relabels a level.
   *
   * @param id the level
   * @param body the new price and label
   * @param principal the signed-in account, which must be the exchange owner
   * @return the level after the change
   * @throws ResponseStatusException 404 for an unknown level, 400 for a bad price or label
   */
  @PutMapping("/{id}")
  public LevelView move(@PathVariable long id, @RequestBody MoveLevel body, Principal principal) {
    UUID user = user(principal);
    if (body == null) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "price is required");
    }
    try {
      return LevelView.from(levels.move(user, id, body.price(), body.note()));
    } catch (NoSuchElementException e) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, e.getMessage());
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    }
  }

  /**
   * Removes a level.
   *
   * @param id the level
   * @param principal the signed-in account, which must be the exchange owner
   * @return 204, or 404 when there was none
   */
  @DeleteMapping("/{id}")
  public ResponseEntity<Void> remove(@PathVariable long id, Principal principal) {
    return levels.remove(user(principal), id)
        ? ResponseEntity.noContent().build()
        : ResponseEntity.notFound().build();
  }

  /** The signed-in owner's id. */
  private UUID user(Principal principal) {
    OwnerOnly.require(owner, principal);
    return UUID.fromString(principal.getName());
  }

  /**
   * Body of a new level.
   *
   * @param symbol instrument, for example XAUTUSD
   * @param price the level, above zero
   * @param note optional label, at most 60 characters
   */
  public record NewLevel(String symbol, BigDecimal price, String note) {}

  /**
   * Body of a move.
   *
   * @param price the new price, above zero
   * @param note the label, optional (null removes it)
   */
  public record MoveLevel(BigDecimal price, String note) {}

  /**
   * One level as the chart shows it. Prices are strings so no decimals are lost (IR-09).
   *
   * @param id the level
   * @param symbol instrument
   * @param price the level
   * @param note label, or null
   * @param createdAt when it was drawn
   * @param lastReachedAt when price last reached it, or null
   */
  public record LevelView(
      long id, String symbol, String price, String note, Instant createdAt, Instant lastReachedAt) {

    /**
     * Maps the domain record.
     *
     * @param l the level
     * @return the view
     */
    static LevelView from(UserLevel l) {
      return new LevelView(
          l.id(),
          l.symbol(),
          l.price().stripTrailingZeros().toPlainString(),
          l.note(),
          l.createdAt(),
          l.lastReachedAt());
    }
  }
}
