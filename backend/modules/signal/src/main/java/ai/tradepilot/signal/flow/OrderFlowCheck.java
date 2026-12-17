package ai.tradepilot.signal.flow;

import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.marketdata.orderflow.OrderFlowMeter;
import ai.tradepilot.marketdata.orderflow.OrderFlowReading;
import ai.tradepilot.marketdata.orderflow.OrderFlowReading.Control;
import ai.tradepilot.signal.decision.Evaluation;
import ai.tradepilot.signal.decision.SkipReason;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * The buyers vs sellers check (ADR-0079). An accepted plan is skipped when the other side clearly
 * controls the real market's trading right now: a buy while sellers have the control share of the
 * last few minutes' volume, or a sell while buyers have it. Balanced or quiet trading, or no
 * reading at all, lets the trade through, so the check only stops entries straight into the push
 * of the other side and never makes the autopilot wait for perfect flow.
 */
@Component
public class OrderFlowCheck {

  private static final Logger log = LoggerFactory.getLogger(OrderFlowCheck.class);

  private final OrderFlowCheckSettings settings;
  private final OrderFlowMeter meter;

  /**
   * @param settings on or off
   * @param meter the buyers vs sellers meter
   */
  public OrderFlowCheck(OrderFlowCheckSettings settings, OrderFlowMeter meter) {
    this.settings = settings;
    this.meter = meter;
  }

  /**
   * A check that lets everything through, for tests and when no meter is wired.
   *
   * @return the check
   */
  public static OrderFlowCheck off() {
    return new OrderFlowCheck(new OrderFlowCheckSettings(false), null);
  }

  /**
   * Applies the check to an evaluation.
   *
   * @param symbol instrument
   * @param evaluation code's evaluation of the plan
   * @return the same evaluation, or a rejection when the other side is in control
   */
  public Evaluation apply(String symbol, Evaluation evaluation) {
    if (!(evaluation instanceof Evaluation.Accepted accepted)) {
      return evaluation;
    }
    Optional<String> against = against(symbol, accepted.signal().direction());
    if (against.isEmpty()) {
      return evaluation;
    }
    log.info("{} {} skipped: {}", symbol, accepted.signal().direction(), against.get());
    return new Evaluation.Rejected(SkipReason.ORDER_FLOW_AGAINST, against.get());
  }

  /**
   * Why a trade in this direction should wait, or empty when the flow allows it.
   *
   * @param symbol instrument
   * @param direction the trade's side
   * @return the plain reason, or empty
   */
  public Optional<String> against(String symbol, Direction direction) {
    if (!settings.enabled() || meter == null) {
      return Optional.empty();
    }
    Optional<OrderFlowReading> reading = meter.reading(symbol);
    if (reading.isEmpty()) {
      return Optional.empty();
    }
    OrderFlowReading r = reading.get();
    long minutes = Math.max(1, r.window().toMinutes());
    if (direction == Direction.LONG && r.control() == Control.SELLERS) {
      return Optional.of(
          "Sellers are in control (%d%% of the last %d minutes' trading); a buy waits until"
                  .formatted(r.sellPercent(), minutes)
              + " buyers step back in.");
    }
    if (direction == Direction.SHORT && r.control() == Control.BUYERS) {
      return Optional.of(
          "Buyers are in control (%d%% of the last %d minutes' trading); a sell waits until"
                  .formatted(r.buyPercent(), minutes)
              + " sellers step back in.");
    }
    return Optional.empty();
  }

  /**
   * The meter's line for the AI's brief, or an empty string when there is no reading.
   *
   * @param symbol instrument
   * @return one line ending in a line break, or ""
   */
  public String describe(String symbol) {
    if (meter == null) {
      return "";
    }
    return meter
        .reading(symbol)
        .map(r -> "- buyers vs sellers (real-market trades): " + r.describe() + "\n")
        .orElse("");
  }
}
