package ai.tradepilot.notification.command;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Phone command settings, bound from {@code tradepilot.alerts.commands.*} (ADR-0051). The bot
 * itself (token, chat id) is shared with the alerts: {@code tradepilot.alerts.telegram.*}.
 *
 * @param enabled whether the bot listens for commands; with alerts off or no bot set up it never
 *     listens
 * @param pollWait how long one Telegram long poll waits for a new message (Telegram allows up to 50
 *     s; a command arrives the moment it is sent either way)
 * @param confirmFor how long the "Yes, close everything" button works after {@code /panic}
 * @param maxAge commands older than this are ignored, so a {@code /panic} typed while the app was
 *     down is not acted on hours later
 */
@ConfigurationProperties("tradepilot.alerts.commands")
public record CommandSettings(
    @DefaultValue("true") boolean enabled,
    @DefaultValue("25s") Duration pollWait,
    @DefaultValue("60s") Duration confirmFor,
    @DefaultValue("2m") Duration maxAge) {}
