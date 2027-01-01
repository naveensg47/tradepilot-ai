package ai.tradepilot.api.indexes;

import ai.tradepilot.indexes.IndexBreadth;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Today's sector and share moves of the Zerodha account's Home (ADR-0199). Signed-in users. */
@RestController
@RequestMapping("/api/v1/indexes/breadth")
public class IndexBreadthController {

  private final IndexBreadth breadth;

  /**
   * @param breadth the moves
   */
  public IndexBreadthController(IndexBreadth breadth) {
    this.breadth = breadth;
  }

  /**
   * The newest known moves.
   *
   * @return the moves
   */
  @GetMapping
  public IndexBreadth.Breadth get() {
    return breadth.current();
  }
}
