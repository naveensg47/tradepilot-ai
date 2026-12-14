package ai.tradepilot.notification;

import ai.tradepilot.notification.command.ReportTexts;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Sends the "what if" report of the week every Sunday evening (ADR-0020 section 5, ADR-0058), when
 * the trader has the alert switched on. Markets are quiet then, so there is time to read it.
 */
@Component
public class WeeklyWhatIf {

  private static final Logger log = LoggerFactory.getLogger(WeeklyWhatIf.class);

  private final ReportTexts reports;
  private final AlertService alerts;

  /**
   * @param reports writes the report
   * @param alerts delivers it, honouring the trader's switches and sleep mode
   */
  public WeeklyWhatIf(ReportTexts reports, AlertService alerts) {
    this.reports = reports;
    this.alerts = alerts;
  }

  /** Builds and sends the report; a failure is logged and waits for next week. */
  @Scheduled(
      cron = "${tradepilot.alerts.what-if-cron:0 0 20 * * SUN}",
      zone = "${tradepilot.alerts.zone:Asia/Kolkata}")
  public void send() {
    try {
      AlertService.Outcome outcome = alerts.deliver(new Alert(AlertType.WHAT_IF, reports.whatIf()));
      log.info("Weekly what-if report: {}", outcome);
    } catch (RuntimeException e) {
      log.warn("Weekly what-if report not sent: {}", e.getMessage());
    }
  }
}
