package ai.tradepilot.context.alerts;

import ai.tradepilot.context.impact.SurpriseEffect;
import java.time.Instant;
import java.util.List;

/**
 * A coming release with its forecast and what results above and below it did before (ADR-0210).
 *
 * @param title calendar title
 * @param time when it is released
 * @param forecast the expected value, or blank
 * @param previous the last value, or blank
 * @param effects what either side did to each market
 */
public record NewsOutlook(
    String title, Instant time, String forecast, String previous, List<SurpriseEffect> effects) {}
