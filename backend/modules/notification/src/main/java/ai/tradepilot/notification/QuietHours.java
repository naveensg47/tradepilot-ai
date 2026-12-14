package ai.tradepilot.notification;

import ai.tradepilot.notification.command.CommandAccount;
import ai.tradepilot.risk.sleep.SleepMode;
import java.util.EnumMap;
import java.util.Map;
import java.util.function.BooleanSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Alerts while the trader sleeps (ADR-0052). In sleep mode only unusual alerts go out (safety
 * stops, Delta or price problems); the others are counted here and summed up in one message when
 * sleep mode ends ({@link WakeUpSummary}). The latest morning report is kept whole, so it still
 * arrives.
 *
 * <p>The counts live in memory: after a restart during the night the summary covers only what was
 * held since the restart. Every alert is still in the app.
 */
@Component
public class QuietHours {

  private static final Logger log = LoggerFactory.getLogger(QuietHours.class);

  /**
   * What was held back while asleep.
   *
   * @param counts held alerts per type
   * @param morningReport the latest morning report text, or {@code null}
   */
  public record Held(Map<AlertType, Integer> counts, String morningReport) {

    /**
     * @return whether nothing was held
     */
    public boolean isEmpty() {
      return counts.isEmpty();
    }
  }

  private final BooleanSupplier asleep;
  private Map<AlertType, Integer> counts = new EnumMap<>(AlertType.class);
  private String morningReport;

  /**
   * @param account the account the bot speaks for
   * @param sleep sleep mode
   */
  @Autowired
  public QuietHours(CommandAccount account, SleepMode sleep) {
    this(() -> account.resolve().map(sleep::asleep).orElse(false));
  }

  /**
   * @param asleep answers whether the trader is asleep now (tests pass a fixed answer)
   */
  public QuietHours(BooleanSupplier asleep) {
    this.asleep = asleep;
  }

  /**
   * @return whether the trader is in sleep mode now; {@code false} when it cannot be told
   */
  public boolean asleep() {
    try {
      return asleep.getAsBoolean();
    } catch (RuntimeException e) {
      log.warn("Sleep mode unknown, sending alerts as usual: {}", e.getMessage());
      return false;
    }
  }

  /**
   * Holds an alert until the trader wakes.
   *
   * @param alert the alert
   */
  public synchronized void hold(Alert alert) {
    counts.merge(alert.type(), 1, Integer::sum);
    if (alert.type() == AlertType.MORNING_REPORT) {
      morningReport = alert.text();
    }
    log.info("Alert {} held for the wake-up summary (sleep mode)", alert.type());
  }

  /**
   * Takes everything held and starts again.
   *
   * @return what was held
   */
  public synchronized Held takeHeld() {
    Held held = new Held(Map.copyOf(counts), morningReport);
    counts = new EnumMap<>(AlertType.class);
    morningReport = null;
    return held;
  }
}
