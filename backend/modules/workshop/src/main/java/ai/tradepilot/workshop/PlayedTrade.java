package ai.tradepilot.workshop;

import ai.tradepilot.common.strategy.TimedResult;
import java.time.Instant;

/**
 * One finished trade a strategy made on past or live prices, on paper.
 *
 * @param openedAt when it was entered
 * @param closedAt when it ended
 * @param direction {@code +1} when it earned from a rise, {@code -1} from a fall
 * @param entry market price at the start
 * @param exit market price at the end
 * @param r result after costs, as a multiple of the money at risk
 * @param cost what charges and the gap between prices took, in the same unit
 * @param ended why it ended, for example {@code TARGET}
 */
public record PlayedTrade(
    Instant openedAt,
    Instant closedAt,
    int direction,
    double entry,
    double exit,
    double r,
    double cost,
    String ended)
    implements TimedResult {

  /** {@inheritDoc} */
  @Override
  public long entryTime() {
    return openedAt.getEpochSecond();
  }
}
