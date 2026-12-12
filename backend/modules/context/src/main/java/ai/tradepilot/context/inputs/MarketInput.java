package ai.tradepilot.context.inputs;

import java.time.Instant;
import java.util.List;

/**
 * One live market input for the AI's read (ADR-0047), for example the order book or the dollar
 * index. Implementations answer from memory or a short cache, so a read never waits long.
 */
public interface MarketInput {

  /**
   * Short name for logs, for example {@code "order book"}.
   *
   * @return the name
   */
  String name();

  /**
   * Plain lines for the AI about one instrument, each starting with {@code "- "}.
   *
   * @param symbol instrument symbol
   * @param now the read time
   * @return the lines, empty when the input has nothing to say or does not apply
   */
  List<String> lines(String symbol, Instant now);
}
