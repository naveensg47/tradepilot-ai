package ai.tradepilot.api.autopilot;

import ai.tradepilot.execution.trade.TradeEvent;
import java.time.Instant;
import java.util.List;

/**
 * A real trade with its audit log, for the trade's detail panel.
 *
 * @param trade the trade
 * @param events every step, oldest first
 */
public record TradeDetailView(TradeView trade, List<Step> events) {

  /**
   * One step of the audit log.
   *
   * @param type kind of step
   * @param detail what happened
   * @param at when
   */
  public record Step(String type, String detail, Instant at) {

    /** Converts a stored event. */
    static Step from(TradeEvent e) {
      return new Step(e.type().name(), e.detail(), e.at());
    }
  }
}
