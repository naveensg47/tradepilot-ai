package ai.tradepilot.notification;

import java.time.Duration;
import java.time.ZoneId;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Alert settings, bound from {@code tradepilot.alerts.*} (ADR-0050). Which alerts are on is not
 * here: the trader switches them in Settings and they are stored in {@code alert_preference}.
 *
 * @param enabled master switch; off stops every alert (the feed still moves on, so switching it on
 *     later does not replay old events)
 * @param zone time zone for times in messages (the trader's)
 * @param outageMinDuration a Delta or price problem must last this long before it is reported, so
 *     short blips stay quiet
 * @param asleepOutageMinDuration the same in sleep mode, longer so the trader is only woken for a
 *     problem that lasts (ADR-0052)
 * @param maxAttempts tries per alert before it is given up, so one bad message never blocks the
 *     rest
 * @param names friendly instrument names, for example {@code XAUTUSD: Gold}; the symbol otherwise
 * @param telegram the Telegram bot
 */
@ConfigurationProperties("tradepilot.alerts")
public record AlertSettings(
    @DefaultValue("true") boolean enabled,
    @DefaultValue("Asia/Kolkata") ZoneId zone,
    @DefaultValue("60s") Duration outageMinDuration,
    @DefaultValue("5m") Duration asleepOutageMinDuration,
    @DefaultValue("5") int maxAttempts,
    @DefaultValue Map<String, String> names,
    @DefaultValue Telegram telegram) {

  /** Copies the map so the settings cannot change after start-up. */
  public AlertSettings {
    names = names == null ? Map.of() : Map.copyOf(names);
    maxAttempts = Math.max(1, maxAttempts);
  }

  /**
   * The friendly name of an instrument.
   *
   * @param symbol exchange symbol, for example {@code XAUTUSD}
   * @return its name, for example {@code Gold}, or the symbol when none is set
   */
  public String nameOf(String symbol) {
    return names.getOrDefault(symbol, symbol);
  }

  /**
   * The Telegram bot (free Bot API). Both values come from {@code .env}; see
   * docs/setup/credentials.md.
   *
   * @param botToken the token BotFather gives; a secret, never logged
   * @param chatId the chat the bot writes to (the trader's own chat with the bot)
   * @param apiUrl Telegram Bot API base URL
   * @param timeout connect and request timeout
   */
  public record Telegram(
      String botToken,
      String chatId,
      @DefaultValue("https://api.telegram.org") String apiUrl,
      @DefaultValue("10s") Duration timeout) {

    /** Trims the values copied from {@code .env}. */
    public Telegram {
      botToken = botToken == null ? "" : botToken.trim();
      chatId = chatId == null ? "" : chatId.trim();
    }

    /**
     * @return {@code true} when both the token and the chat id are set
     */
    public boolean configured() {
      return !botToken.isEmpty() && !chatId.isEmpty();
    }

    /** Never prints the token. */
    @Override
    public String toString() {
      return "Telegram[botToken="
          + (botToken.isEmpty() ? "<none>" : "<set>")
          + ", chatId="
          + (chatId.isEmpty() ? "<none>" : "<set>")
          + ", apiUrl="
          + apiUrl
          + "]";
    }
  }
}
