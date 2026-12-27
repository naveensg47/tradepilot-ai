package ai.tradepilot.notification;

import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.notification.command.CommandAccount;
import ai.tradepilot.risk.discipline.DisciplineEngine;
import ai.tradepilot.risk.discipline.DisciplineState;
import ai.tradepilot.signal.ailed.ReadyTradeNearEvent;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * Sends the "price is near a waiting trade" heads-up (ADR-0152), when the trader has it switched
 * on. Nothing is sent while the kill switch is on or the day is locked: the trade would not be
 * entered anyway.
 */
@Component
public class ReadyNearAlert {

  private static final Logger log = LoggerFactory.getLogger(ReadyNearAlert.class);

  private final AlertService alerts;
  private final AlertSettings settings;
  private final CommandAccount account;
  private final DisciplineEngine discipline;

  /**
   * @param alerts delivers the alert, honouring the trader's switches and sleep mode
   * @param settings instrument names
   * @param account the account the bot speaks for
   * @param discipline whether that account may open trades now
   */
  public ReadyNearAlert(
      AlertService alerts,
      AlertSettings settings,
      CommandAccount account,
      DisciplineEngine discipline) {
    this.alerts = alerts;
    this.settings = settings;
    this.account = account;
    this.discipline = discipline;
  }

  /**
   * Sends the heads-up on its own thread; a failure is logged, never thrown. It is not retried: a
   * late heads-up is of no use.
   *
   * @param event the waiting trade and the price
   */
  @Async
  @EventListener
  public void onNear(ReadyTradeNearEvent event) {
    try {
      if (stoppedForTheDay()) {
        log.info("Heads-up {} not sent: no new trades now", event.trade().symbol());
        return;
      }
      AlertService.Outcome outcome = alerts.deliver(new Alert(AlertType.READY_NEAR, text(event)));
      log.info("Heads-up {} #{}: {}", event.trade().symbol(), event.trade().id(), outcome);
    } catch (RuntimeException e) {
      log.warn("Heads-up not sent: {}", e.getMessage());
    }
  }

  /** Kill switch on, or the day's limits used up; {@code false} when it cannot be told. */
  private boolean stoppedForTheDay() {
    try {
      return account
          .resolve()
          .map(user -> discipline.evaluate(user).state())
          .filter(s -> s == DisciplineState.KILLED || s == DisciplineState.LOCKED_FOR_DAY)
          .isPresent();
    } catch (RuntimeException e) {
      log.warn("Trading state unknown, sending the heads-up: {}", e.getMessage());
      return false;
    }
  }

  /** The message, for example "👀 Gold is near a waiting trade: Buy at 2,650.5". */
  String text(ReadyTradeNearEvent event) {
    var idea = event.trade().idea();
    return "👀 "
        + settings.nameOf(event.trade().symbol())
        + " is near a waiting trade: "
        + (idea.direction() == Direction.LONG ? "Buy" : "Sell")
        + " at "
        + price(idea.trigger())
        + "\nPrice now "
        + price(event.price())
        + ", "
        + price(event.pointsAway())
        + " points away\nStop "
        + price(idea.stop())
        + " · Target 1 "
        + price(idea.target1())
        + "\nIf the price gets there, the app checks the trade once more before entering.";
  }

  /** A price with thousands separators and at most two decimals. */
  private static String price(double value) {
    return new DecimalFormat("#,##0.##", DecimalFormatSymbols.getInstance(Locale.ENGLISH))
        .format(value);
  }
}
