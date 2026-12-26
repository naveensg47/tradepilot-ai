package ai.tradepilot.api.research;

import ai.tradepilot.backtest.aitest.AiTestBusyException;
import ai.tradepilot.backtest.aitest.AiTestOptions;
import ai.tradepilot.backtest.aitest.AiTestRequest;
import ai.tradepilot.backtest.aitest.AiTestService;
import ai.tradepilot.backtest.aitest.Scoreboard;
import java.security.Principal;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Tests of the AI on past markets (ADR-0137). Starting one costs money inside the daily AI cap, so
 * the options with the expected cost come first.
 */
@RestController
@RequestMapping("/api/v1/ai-tests")
public class AiTestController {

  private static final int LISTED = 10;

  private final AiTestService tests;

  /**
   * @param tests runs and scores the tests
   */
  public AiTestController(AiTestService tests) {
    this.tests = tests;
  }

  /**
   * What can be tested and what it would cost.
   *
   * @return the choices
   */
  @GetMapping("/options")
  public AiTestOptions options() {
    return tests.options();
  }

  /**
   * What all answers so far say.
   *
   * @param principal the signed-in user
   * @return each version against chance
   */
  @GetMapping("/scoreboard")
  public Scoreboard scoreboard(Principal principal) {
    return tests.scoreboard(user(principal));
  }

  /**
   * The user's newest tests.
   *
   * @param principal the signed-in user
   * @return newest first
   */
  @GetMapping
  public List<AiTestView> recent(Principal principal) {
    return tests.recent(user(principal), LISTED).stream().map(AiTestView::from).toList();
  }

  /**
   * Starts a test.
   *
   * @param principal the signed-in user
   * @param request what to test; everything is optional
   * @return the started test
   */
  @PostMapping
  @ResponseStatus(HttpStatus.ACCEPTED)
  public AiTestView start(
      Principal principal, @RequestBody(required = false) AiTestRequest request) {
    try {
      return AiTestView.from(tests.start(user(principal), request));
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    } catch (IllegalStateException e) {
      throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
    } catch (AiTestBusyException e) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, e.getMessage());
    }
  }

  /**
   * Stops a test; answers already in keep counting.
   *
   * @param principal the signed-in user
   * @param id the test
   * @return the test
   */
  @PostMapping("/{id}/stop")
  public AiTestView stop(Principal principal, @PathVariable long id) {
    return tests
        .stop(user(principal), id)
        .map(AiTestView::from)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such test"));
  }

  private static UUID user(Principal principal) {
    try {
      return UUID.fromString(principal.getName());
    } catch (RuntimeException e) {
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign in again");
    }
  }
}
