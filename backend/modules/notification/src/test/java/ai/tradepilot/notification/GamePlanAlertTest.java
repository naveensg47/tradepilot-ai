package ai.tradepilot.notification;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.gameplan.GamePlanNotes;
import ai.tradepilot.signal.gameplan.GamePlan;
import ai.tradepilot.signal.gameplan.GamePlanMadeEvent;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The morning plan goes out in plain words with local times; a plan asked for in the app does not.
 */
class GamePlanAlertTest {

  private static final Instant MADE = Instant.parse("2026-12-17T07:00:00Z");

  private final FakeChannel channel = new FakeChannel();
  private final GamePlanAlert alert =
      new GamePlanAlert(
          new AlertService(
              channel,
              new InMemoryAlertPreferences(),
              TestSettings.settings(),
              new QuietHours(() -> false),
              Clock.fixed(MADE, ZoneOffset.UTC)),
          TestSettings.settings());

  private static GamePlan plan(GamePlanNotes notes) {
    return new GamePlan(
        LocalDate.of(2026, 12, 17),
        MADE,
        notes,
        List.of(new GamePlan.Moment("US CPI", Instant.parse("2026-12-17T13:30:00Z"))),
        List.of(new GamePlan.Moment("London open", Instant.parse("2026-12-17T08:00:00Z"))),
        List.of());
  }

  @Test
  void theMorningPlanIsSentWithLeanLevelsAndLocalTimes() {
    GamePlanNotes notes =
        new GamePlanNotes(
            List.of(
                new GamePlanNotes.MarketPlan(
                    "XAUTUSD",
                    GamePlanNotes.Lean.UP,
                    "Buyers held yesterday's low twice.",
                    List.of(new GamePlanNotes.Level(new BigDecimal("2650.50"), "yesterday's low")),
                    "A buy on a close above 2,680.",
                    "A buy if 2,650 holds.")),
            "CPI at 19:00 IST decides gold's day.",
            null,
            null);

    alert.onPlan(new GamePlanMadeEvent(plan(notes), true));

    assertThat(channel.sent)
        .singleElement()
        .asString()
        .contains("Today's game plan")
        .contains("Gold: leaning up, looking for buys")
        .contains("Key prices: 2,650.5 yesterday's low")
        .contains("If it rises: A buy on a close above 2,680.")
        .contains("Big news today: US CPI 19:00 IST")
        .contains("Market opens: London open 13:30 IST")
        .contains("A plan, not a promise");
  }

  @Test
  void aPlanAskedForInTheAppIsNotSentAndAMissingAiPlanIsSaid() {
    GamePlanNotes none = GamePlanNotes.unavailable("No Claude API key configured", null);

    alert.onPlan(new GamePlanMadeEvent(plan(none), false));
    assertThat(channel.sent).isEmpty();

    assertThat(alert.text(plan(none)))
        .contains("The AI could not write today's plan (No Claude API key configured)")
        .contains("US CPI 19:00 IST");
  }
}
