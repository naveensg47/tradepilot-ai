package ai.tradepilot.risk.discipline;

import java.time.Duration;
import java.time.ZoneId;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Discipline layer settings that are not user limits, bound from {@code tradepilot.discipline.*}.
 *
 * @param resetZone time zone of the daily reset at 00:00 (Phase 2 has one zone; per-user zones
 *     arrive with user profiles in Phase 4)
 * @param maxDecisionAge an entry is not sent when more than this has passed since the candle closed
 *     (decision freshness, ADR-0020)
 * @param maxTickAge an instrument without a live price for this long cannot be entered
 * @param evaluateEvery how often every account's state is re-evaluated, so trips are recorded even
 *     when nobody is looking
 * @param killVerifyPause how long the kill switch waits before its final check of the exchange, so
 *     a fill that arrives late still shows (ADR-0069)
 */
@ConfigurationProperties("tradepilot.discipline")
public record DisciplineProperties(
    @DefaultValue("Asia/Kolkata") ZoneId resetZone,
    @DefaultValue("60s") Duration maxDecisionAge,
    @DefaultValue("5s") Duration maxTickAge,
    @DefaultValue("15s") Duration evaluateEvery,
    @DefaultValue("500ms") Duration killVerifyPause) {

  /** Returns the defaults, for tests. */
  public static DisciplineProperties defaults() {
    return new DisciplineProperties(
        ZoneId.of("Asia/Kolkata"),
        Duration.ofSeconds(60),
        Duration.ofSeconds(5),
        Duration.ofSeconds(15),
        Duration.ofMillis(500));
  }
}
