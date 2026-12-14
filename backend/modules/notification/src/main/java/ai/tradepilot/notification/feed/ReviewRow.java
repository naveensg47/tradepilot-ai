package ai.tradepilot.notification.feed;

import java.time.LocalDate;

/**
 * One nightly review (table {@code daily_review}) whose morning report is sent.
 *
 * @param id row id, the feed's cursor
 * @param reviewDate the day reviewed
 * @param report the morning report, ready to read
 */
public record ReviewRow(long id, LocalDate reviewDate, String report) {}
