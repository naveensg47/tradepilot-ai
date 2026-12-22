package ai.tradepilot.signal.levelcalls;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.analysis.levels.LevelHabits;
import ai.tradepilot.analysis.levels.LevelHabits.Share;
import ai.tradepilot.analysis.levels.LevelOutlook;
import ai.tradepilot.analysis.levels.LevelReader;
import ai.tradepilot.analysis.levels.LevelState;
import ai.tradepilot.marketdata.CandleRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The level part of the AI's read (ADR-0122). */
class LevelOutlookBriefTest {

  private static final Instant NOW = Instant.parse("2026-12-22T06:00:00Z");

  private final LevelReader reader = mock(LevelReader.class);
  private final CandleRepository candles = mock(CandleRepository.class);
  private final LevelCallService calls = mock(LevelCallService.class);

  @BeforeEach
  void oneLevel() {
    Share share = new Share(100, 80);
    when(reader.around(any(), anyDouble()))
        .thenReturn(
            List.of(new LevelOutlook(3640, true, true, LevelState.AHEAD, 3, 2, 0, 3655, 3622, -1)));
    when(reader.habits(any()))
        .thenReturn(new LevelHabits(60, 400, share, share, share, share, 0.6, 1.4));
    when(reader.hourlyRange(any())).thenReturn(10.0);
    when(calls.describe("XAUTUSD")).thenReturn("Your level calls: 6 of 9 right\n");
  }

  private LevelOutlookBrief brief(boolean enabled) {
    return new LevelOutlookBrief(
        reader, candles, calls, new LevelOutlookSettings(enabled, 60, Duration.ofHours(6), 7));
  }

  @Test
  void listsTheLevelsTheHabitsAndTheRecord() {
    assertThat(brief(true).describe("XAUTUSD", NOW, 3630))
        .startsWith("Levels ahead:\n- resistance 3640 (yesterday's high), 10 points above")
        .contains("tested 3 times in 10 days, held 2", "against the 1h and 4h trend")
        .contains("next level 3655 (15 points on)", "next level 3622 (18 points)")
        .contains("measured on this market", "Your level calls: 6 of 9 right");
  }

  @Test
  void countsTheHabitsOnceInSixHours() {
    LevelOutlookBrief brief = brief(true);
    brief.describe("XAUTUSD", NOW, 3630);
    brief.describe("XAUTUSD", NOW.plus(Duration.ofHours(5)), 3630);
    verify(reader, times(1)).habits(any());

    brief.describe("XAUTUSD", NOW.plus(Duration.ofHours(7)), 3630);
    verify(reader, times(2)).habits(any());
  }

  @Test
  void aFailureNeverStopsARead() {
    when(calls.describe("XAUTUSD")).thenThrow(new IllegalStateException("db"));
    assertThat(brief(true).describe("XAUTUSD", NOW, 3630)).contains("resistance 3640");

    when(candles.findLatest(any(), any(), any(), anyInt())).thenThrow(new IllegalStateException());
    assertThat(brief(true).describe("XAUTUSD", NOW, 3630)).isEmpty();
  }

  @Test
  void canBeSwitchedOff() {
    assertThat(brief(false).describe("XAUTUSD", NOW, 3630)).isEmpty();
  }
}
