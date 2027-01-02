package ai.tradepilot.context.alerts;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * High-impact news alerts, under {@code tradepilot.context.news-alerts} (ADR-0047).
 *
 * @param enabled read the calendar and raise alerts at all
 * @param url this week's calendar as JSON (ForexFactory export, free, no key; read at most every 30
 *     minutes as its publisher asks)
 * @param countries currencies whose events count (gold and bitcoin follow the US dollar)
 * @param impacts impact levels that count (High, Medium, Low)
 * @param alertBefore an alert starts this long before a release
 * @param releasedFor a release stays "just released" this long
 * @param lookAhead later events within this window are listed for the AI too
 */
@ConfigurationProperties("tradepilot.context.news-alerts")
public record NewsAlertSettings(
    @DefaultValue("true") boolean enabled,
    @DefaultValue("https://nfs.faireconomy.media/ff_calendar_thisweek.json") String url,
    @DefaultValue("USD") List<String> countries,
    @DefaultValue("High") List<String> impacts,
    @DefaultValue("30m") Duration alertBefore,
    @DefaultValue("45m") Duration releasedFor,
    @DefaultValue("24h") Duration lookAhead) {}
