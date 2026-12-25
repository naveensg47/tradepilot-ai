package ai.tradepilot.api.research;

import ai.tradepilot.backtest.research.adopt.AdoptionRecord;
import ai.tradepilot.backtest.research.adopt.AdoptionService;
import ai.tradepilot.backtest.research.history.HistoryCoverage;
import ai.tradepilot.backtest.research.search.SearchBusyException;
import ai.tradepilot.backtest.research.search.SearchRequest;
import ai.tradepilot.backtest.research.search.StrategySearchService;
import java.security.Principal;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Strategy research (Phase 3c, ADR-0030): start a search over one to two years of candles, follow
 * it, read what it found, and adopt a found strategy for an instrument and style. A search never
 * calls the AI and never changes a live setting; adopting is the trader's explicit choice.
 */
@RestController
@RequestMapping("/api/v1")
public class StrategyResearchController {

  private static final Logger log = LoggerFactory.getLogger(StrategyResearchController.class);
  private static final int MAX_LIST = 50;

  private final StrategySearchService searches;
  private final AdoptionService adoptions;

  /**
   * @param searches strategy searches
   * @param adoptions adopted strategies
   */
  public StrategyResearchController(StrategySearchService searches, AdoptionService adoptions) {
    this.searches = searches;
    this.adoptions = adoptions;
  }

  /**
   * Starts a search in the background; poll {@code GET /strategy-searches/{id}} for progress.
   *
   * @param principal signed-in user
   * @param request instruments, years and styles (all optional)
   * @return the running search
   * @throws ResponseStatusException 400 for a bad request, 409 when one is already running
   */
  @PostMapping("/strategy-searches")
  @ResponseStatus(HttpStatus.ACCEPTED)
  public StrategySearchView start(
      Principal principal, @RequestBody(required = false) SearchRequest request) {
    try {
      return StrategySearchView.from(searches.start(user(principal), request));
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    } catch (SearchBusyException e) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, e.getMessage());
    }
  }

  /**
   * Past searches, newest first, without results.
   *
   * @param principal signed-in user
   * @param limit maximum rows, 1 to 50
   * @return searches
   */
  @GetMapping("/strategy-searches")
  public List<StrategySearchView> list(
      Principal principal, @RequestParam(defaultValue = "10") int limit) {
    if (limit < 1 || limit > MAX_LIST) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "limit must be between 1 and " + MAX_LIST);
    }
    return searches.recent(user(principal), limit).stream().map(StrategySearchView::from).toList();
  }

  /**
   * One search with what it found.
   *
   * @param principal signed-in user
   * @param id search id
   * @return the search
   */
  @GetMapping("/strategy-searches/{id}")
  public StrategySearchView get(Principal principal, @PathVariable long id) {
    return searches
        .find(user(principal), id)
        .map(StrategySearchView::from)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such search"));
  }

  /**
   * Research history stored now.
   *
   * @return per instrument and candle size: count, first and last candle
   */
  @GetMapping("/research/history")
  public List<HistoryCoverage> history() {
    return searches.coverage();
  }

  /**
   * Strategies in use.
   *
   * @param principal signed-in user
   * @return one per instrument and style at most
   */
  @GetMapping("/adopted-strategies")
  public List<AdoptedStrategyView> adopted(Principal principal) {
    return adoptions.active(user(principal)).stream().map(AdoptedStrategyView::from).toList();
  }

  /**
   * Adopts a found strategy for its instrument and style, replacing the one in use.
   *
   * @param principal signed-in user
   * @param request search and strategy ids
   * @return the adoption
   * @throws ResponseStatusException 400 when unknown, 422 when it failed on unseen months
   */
  @PostMapping("/adopted-strategies")
  @ResponseStatus(HttpStatus.CREATED)
  public AdoptedStrategyView adopt(Principal principal, @RequestBody AdoptRequest request) {
    if (request == null || request.searchId() == null || request.candidateId() == null) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "searchId and candidateId are required");
    }
    UUID user = user(principal);
    try {
      return AdoptedStrategyView.from(
          adoptions.adopt(user, request.searchId(), request.candidateId()));
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    } catch (IllegalStateException e) {
      log.info("Adoption refused for {}: {}", user, e.getMessage());
      throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
    }
  }

  /**
   * Adopts a regime playbook for its instrument and style (ADR-0032), replacing what was in use.
   *
   * @param principal signed-in user
   * @param request search and playbook ids
   * @return the adopted parts
   * @throws ResponseStatusException 400 when unknown, 422 when it failed on unseen months
   */
  @PostMapping("/adopted-playbooks")
  @ResponseStatus(HttpStatus.CREATED)
  public List<AdoptedStrategyView> adoptPlaybook(
      Principal principal, @RequestBody AdoptPlaybookRequest request) {
    if (request == null || request.searchId() == null || request.playbookId() == null) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "searchId and playbookId are required");
    }
    UUID user = user(principal);
    try {
      return adoptions.adoptPlaybook(user, request.searchId(), request.playbookId()).stream()
          .map(AdoptedStrategyView::from)
          .toList();
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    } catch (IllegalStateException e) {
      log.info("Playbook adoption refused for {}: {}", user, e.getMessage());
      throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
    }
  }

  /**
   * Stops using an adopted strategy, or the whole playbook it is part of; its slot is
   * empty again and the AI keeps reading the market.
   *
   * @param principal signed-in user
   * @param id adoption id
   */
  @DeleteMapping("/adopted-strategies/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void retire(Principal principal, @PathVariable long id) {
    if (!adoptions.retire(user(principal), id)) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No such strategy in use");
    }
  }

  /**
   * The account's strategy adoption record (R14): every adoption and retirement, newest first, with
   * who made it (the trader or the daily health check), the search behind it and why. The record is
   * append-only.
   *
   * @param principal signed-in user
   * @param limit most lines, 1 to 200 (default 50)
   * @return the lines
   */
  @GetMapping("/adopted-strategies/record")
  public List<AdoptionRecord> adoptionRecord(
      Principal principal, @RequestParam(defaultValue = "50") int limit) {
    if (limit < 1 || limit > 200) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "limit must be 1 to 200");
    }
    return adoptions.history(user(principal), limit);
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
