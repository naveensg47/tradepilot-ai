package ai.tradepilot.notification.command;

import ai.tradepilot.notification.Alert;
import ai.tradepilot.notification.AlertSettings;
import ai.tradepilot.notification.AlertType;
import ai.tradepilot.signal.review.DailyReview;
import ai.tradepilot.signal.review.DailyReviewRepository;
import ai.tradepilot.signal.whatif.WhatIfService;
import ai.tradepilot.signal.whatif.WhatIfText;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * The two reports the phone can ask for (ADR-0058): the latest morning report ({@code /debrief})
 * and the "what if" replay of the last week's calls ({@code /whatif}). Read-only.
 */
@Component
public class ReportTexts {

  /** Days the "what if" report covers on the phone. */
  public static final int WHAT_IF_DAYS = 7;

  private static final Logger log = LoggerFactory.getLogger(ReportTexts.class);

  private static final DateTimeFormatter DAY =
      DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH);

  private final DailyReviewRepository reviews;
  private final WhatIfService whatIf;
  private final AlertSettings settings;

  /**
   * @param reviews stored nightly reviews
   * @param whatIf the "what if" report
   * @param settings friendly instrument names
   */
  public ReportTexts(DailyReviewRepository reviews, WhatIfService whatIf, AlertSettings settings) {
    this.reviews = reviews;
    this.whatIf = whatIf;
    this.settings = settings;
  }

  /**
   * The latest morning report, or a short note when none is written yet.
   *
   * @return plain text
   */
  public String debrief() {
    String text =
        reviews
            .latest()
            .map(ReportTexts::debrief)
            .orElse(
                "No morning report yet. The nightly review writes one at 06:30 IST once the AI"
                    + " has made calls.");
    return fit(text);
  }

  /**
   * The "what if" report of the last week.
   *
   * @return plain text
   */
  public String whatIf() {
    try {
      return fit(WhatIfText.message(whatIf.lastDays(WHAT_IF_DAYS), settings.names()));
    } catch (RuntimeException e) {
      log.warn("What-if report failed: {}", e.getMessage());
      return "The what-if report could not be built just now. Try again in a minute.";
    }
  }

  /** Keeps a message within Telegram's limit, the same way alerts are. */
  private static String fit(String text) {
    return new Alert(AlertType.MORNING_REPORT, text).text();
  }

  /** One review as a message. */
  private static String debrief(DailyReview r) {
    String report = r.report() == null ? "" : r.report().trim();
    return "☀️ Morning report for " + DAY.format(r.reviewDate()) + "\n\n" + report;
  }
}
