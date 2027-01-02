package ai.tradepilot.signal.closed;

import ai.tradepilot.context.closed.ClosedMarket;
import ai.tradepilot.context.closed.ClosedMarketSource;
import ai.tradepilot.signal.pipeline.WeekendPrep;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * Gold's world market at weekends, holidays included. The token's weekend move is shown, but no
 * likely opening: it was on the right side only 59% of the time in the study.
 */
@Component
public class GoldClosed implements ClosedMarketSource {

  private static final String SYMBOL = "XAUTUSD";

  private final WeekendPrep weekends;

  /**
   * @param weekends when gold's weekend starts and ends
   */
  public GoldClosed(WeekendPrep weekends) {
    this.weekends = weekends;
  }

  /** {@inheritDoc} */
  @Override
  public List<ClosedMarket> closedAt(Instant now) {
    return weekends.weekend(SYMBOL, now).filter(w -> !now.isBefore(w.close())).stream()
        .map(w -> new ClosedMarket(SYMBOL, "Gold", w.close(), w.reopen(), null))
        .toList();
  }
}
