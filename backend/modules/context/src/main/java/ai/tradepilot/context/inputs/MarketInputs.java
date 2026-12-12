package ai.tradepilot.context.inputs;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Facade over every {@link MarketInput} (ADR-0047): joins their lines into one block for the AI's
 * read. A failing input is logged and left out, so the read always goes ahead.
 */
@Service
public class MarketInputs {

  private static final Logger log = LoggerFactory.getLogger(MarketInputs.class);

  private final List<MarketInput> inputs;
  private final Clock clock;

  /**
   * @param inputs every input bean, in Spring order
   * @param clock time source
   */
  public MarketInputs(List<MarketInput> inputs, Clock clock) {
    this.inputs = List.copyOf(inputs);
    this.clock = clock;
  }

  /**
   * All lines for one instrument now.
   *
   * @param symbol instrument symbol
   * @return the lines, possibly empty
   */
  public List<String> lines(String symbol) {
    Instant now = clock.instant();
    List<String> all = new ArrayList<>();
    for (MarketInput input : inputs) {
      try {
        all.addAll(input.lines(symbol, now));
      } catch (RuntimeException e) {
        log.warn("Market input '{}' for {} left out: {}", input.name(), symbol, e.getMessage());
      }
    }
    log.debug("Market inputs for {}: {} line(s)", symbol, all.size());
    return all;
  }

  /**
   * The lines as one text block for the prompt.
   *
   * @param symbol instrument symbol
   * @return the block, or an empty string
   */
  public String describe(String symbol) {
    List<String> lines = lines(symbol);
    return lines.isEmpty() ? "" : String.join("\n", lines) + "\n";
  }
}
