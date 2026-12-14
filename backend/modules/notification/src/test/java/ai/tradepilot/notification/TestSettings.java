package ai.tradepilot.notification;

import java.time.Duration;
import java.time.ZoneId;
import java.util.Map;

/** Alert settings for tests. */
public final class TestSettings {

  private TestSettings() {}

  /**
   * @return alerts on, IST, 60 s outage minimum, 3 tries, gold and bitcoin names
   */
  public static AlertSettings settings() {
    return new AlertSettings(
        true,
        ZoneId.of("Asia/Kolkata"),
        Duration.ofSeconds(60),
        Duration.ofMinutes(5),
        3,
        Map.of("XAUTUSD", "Gold", "BTCUSD", "Bitcoin"),
        new AlertSettings.Telegram(
            "123:abc", "42", "https://api.telegram.org", Duration.ofSeconds(5)));
  }
}
