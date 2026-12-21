package ai.tradepilot.notification;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.signal.mylevels.UserLevel;
import ai.tradepilot.signal.mylevels.UserLevelReachedEvent;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Tests the wording of the chart-level alert (ADR-0111). */
class UserLevelAlertTest {

  private static final Instant AT = Instant.parse("2026-12-21T09:00:00Z");

  @Test
  void saysWhichLevelWhichWayAndTheLabel() {
    var level =
        new UserLevel(
            1, UUID.randomUUID(), "XAUTUSD", new BigDecimal("2650.5"), "old high", AT, AT, null);
    var alert = new UserLevelAlert(null, TestSettings.settings());

    String text = alert.text(new UserLevelReachedEvent(level, 2651.2, true, AT));

    assertThat(text)
        .startsWith("📍 ")
        .contains("reached your level 2,650.5 (rising) · old high")
        .contains("Price now 2,651.2");
  }
}
