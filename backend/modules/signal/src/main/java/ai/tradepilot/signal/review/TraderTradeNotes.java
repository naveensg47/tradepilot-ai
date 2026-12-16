package ai.tradepilot.signal.review;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * The trader's journal notes on trades (ADR-0056), as lines for the nightly review to read. A port,
 * so the review does not depend on the journal module.
 */
public interface TraderTradeNotes {

  /**
   * Notes written or changed in a window, newest first, one line each, such as {@code "BTCUSD LONG
   * closed -12.40: stopped by the CPI spike [news]"}.
   *
   * @param userId whose notes (the exchange owner's, ADR-0071)
   * @param from window start
   * @param to window end
   * @return plain-text lines
   */
  List<String> linesBetween(UUID userId, Instant from, Instant to);
}
