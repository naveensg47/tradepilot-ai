package ai.tradepilot.signal.review;

import java.time.ZoneId;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Nightly review settings, bound from {@code tradepilot.review.*} (ADR-0043). The run time itself
 * is the cron {@code tradepilot.review.cron} (default 06:30) in {@code zone}.
 *
 * @param enabled write a review each morning; off stops the review and its lessons in the reads
 * @param zone the trader's time zone: "yesterday" is a calendar day here
 * @param feedLessons show the latest review's lessons to the AI at every read
 */
@ConfigurationProperties("tradepilot.review")
public record ReviewSettings(
    @DefaultValue("true") boolean enabled,
    @DefaultValue("Asia/Kolkata") ZoneId zone,
    @DefaultValue("true") boolean feedLessons) {}
