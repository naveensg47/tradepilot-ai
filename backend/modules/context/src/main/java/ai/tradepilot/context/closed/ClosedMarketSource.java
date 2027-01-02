package ai.tradepilot.context.closed;

import java.time.Instant;
import java.util.List;

/** Port for modules that know a market's hours (the Strategy pattern): each names its shut ones. */
public interface ClosedMarketSource {

  /**
   * The markets that are shut at a moment.
   *
   * @param now the moment
   * @return the shut markets, possibly none
   */
  List<ClosedMarket> closedAt(Instant now);
}
