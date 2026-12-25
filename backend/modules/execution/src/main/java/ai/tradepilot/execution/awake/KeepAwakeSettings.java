package ai.tradepilot.execution.awake;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Keep-awake settings, bound from {@code tradepilot.keep-awake.*} (ADR-0133).
 *
 * @param enabled whether the app keeps the Mac awake; sleep is noticed and reported either way
 * @param command macOS's own tool for this; absent on other systems, where nothing is held
 * @param minSleep shorter sleeps are ignored
 * @param settleFor how long the computer must stay awake before a sleep counts as over, so the
 *     short wake-ups macOS makes during one sleep do not look like many sleeps
 */
@ConfigurationProperties("tradepilot.keep-awake")
public record KeepAwakeSettings(
    @DefaultValue("true") boolean enabled,
    @DefaultValue("/usr/bin/caffeinate") String command,
    @DefaultValue("60s") Duration minSleep,
    @DefaultValue("90s") Duration settleFor) {}
