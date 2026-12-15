package ai.tradepilot.api.research;

import ai.tradepilot.backtest.research.health.StrategyHealth;
import ai.tradepilot.backtest.research.health.StrategyHealthService;
import java.security.Principal;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Health of adopted strategies (ADR-0067): how each one did on the newest real-market candles, and
 * what the daily check did when one stopped working. The check runs every morning on its own; this
 * also lets the trader run it now.
 */
@RestController
@RequestMapping("/api/v1/strategy-health")
public class StrategyHealthController {

  private static final Logger log = LoggerFactory.getLogger(StrategyHealthController.class);

  private final StrategyHealthService health;

  /**
   * @param health the health check
   */
  public StrategyHealthController(StrategyHealthService health) {
    this.health = health;
  }

  /**
   * The newest check of every adopted strategy and the newest replacements and stops.
   *
   * @param principal signed-in user
   * @return overview
   */
  @GetMapping
  public StrategyHealthService.Overview overview(Principal principal) {
    return health.overview(user(principal));
  }

  /**
   * Checks every adopted strategy now. May take a minute when a strategy needs a replacement
   * search.
   *
   * @param principal signed-in user
   * @return the checks made
   * @throws ResponseStatusException 409 when a check is already running
   */
  @PostMapping("/check")
  public List<StrategyHealth> checkNow(Principal principal) {
    UUID user = user(principal);
    try {
      return health.check(user);
    } catch (IllegalStateException e) {
      log.info("Strategy health check refused: {}", e.getMessage());
      throw new ResponseStatusException(HttpStatus.CONFLICT, e.getMessage());
    }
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
