package ai.tradepilot.backtest.mapreplay;

import java.time.Instant;
import java.util.List;

/** Read-only access to the stored trade-map ideas. */
public interface ReplayIdeaSource {

  /**
   * Ideas armed since a moment that have ended live, oldest first. Re-entries after a wick stop-out
   * (ADR-0060) are left out: they fired at once and have no trigger to replay.
   *
   * @param since earliest arming time
   * @return ideas
   */
  List<ReplayIdea> ideas(Instant since);
}
