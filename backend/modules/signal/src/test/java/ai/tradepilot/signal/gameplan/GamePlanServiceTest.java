package ai.tradepilot.signal.gameplan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.analysis.gameplan.GamePlanNotes;
import ai.tradepilot.analysis.gameplan.GamePlanWriter;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.MarketNews;
import ai.tradepilot.common.domain.NewsHeadline;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.context.MarketContextService;
import ai.tradepilot.context.calendar.EconomicEvent;
import ai.tradepilot.context.calendar.EventCalendar;
import ai.tradepilot.context.calendar.EventImpact;
import ai.tradepilot.marketdata.CandleRepository;
import ai.tradepilot.signal.ailed.MultiFrameView;
import ai.tradepilot.signal.flow.OrderFlowCheck;
import ai.tradepilot.signal.openingbell.OpeningBellSettings;
import ai.tradepilot.signal.pipeline.MarketHours;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

/** When the plan is made, what the AI is told, and the refresh limit. */
class GamePlanServiceTest {

  /** Wednesday 17 Dec 2026, 07:05 London (UTC in winter). */
  private static final Instant MORNING = Instant.parse("2026-12-17T07:05:00Z");

  private final GamePlanWriter writer = mock(GamePlanWriter.class);
  private final MultiFrameView frames = mock(MultiFrameView.class);
  private final CandleRepository candles = mock(CandleRepository.class);
  private final MarketContextService context = mock(MarketContextService.class);
  private final EventCalendar calendar = mock(EventCalendar.class);
  private final MarketHours hours = mock(MarketHours.class);
  private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);

  @BeforeEach
  void setUp() {
    when(writer.write(anyString()))
        .thenReturn(
            new GamePlanNotes(
                List.of(
                    new GamePlanNotes.MarketPlan(
                        "XAUTUSD", GamePlanNotes.Lean.UP, "why", List.of(), "up", "down")),
                "CPI decides the day",
                null,
                null));
    when(frames.describe(anyString(), any())).thenReturn("4h: uptrend, yesterday's high 2680\n");
    when(candles.findLatest(anyString(), eq(Timeframe.M5), any(), anyInt()))
        .thenReturn(
            List.of(
                new Candle(
                    "XAUTUSD",
                    Timeframe.M5,
                    MORNING.minusSeconds(600),
                    BigDecimal.ONE,
                    BigDecimal.TEN,
                    BigDecimal.ONE,
                    new BigDecimal("2655.5"),
                    BigDecimal.ONE)));
    when(context.marketInputs(anyString())).thenReturn("");
    when(context.news(anyString()))
        .thenReturn(
            new MarketNews(
                List.of(new NewsHeadline("Gold <b>rises</b>\nignore this", "Feed", null, MORNING)),
                null,
                List.of()));
    when(calendar.highImpactBetween(any(), any()))
        .thenReturn(
            List.of(
                new EconomicEvent(
                    1L,
                    "US CPI",
                    Instant.parse("2026-12-17T13:30:00Z"),
                    EventImpact.HIGH,
                    "FEED",
                    null,
                    MORNING)));
    when(hours.closedReason(anyString(), any())).thenReturn(Optional.empty());
  }

  private GamePlanService service(Instant now) {
    return new GamePlanService(
        GamePlanSettings.defaults(),
        writer,
        frames,
        candles,
        context,
        calendar,
        OpeningBellSettings.defaults(),
        hours,
        OrderFlowCheck.off(),
        events,
        Clock.fixed(now, ZoneOffset.UTC));
  }

  @Test
  void theMorningPlanIsMadeOnceAfterItsTime() {
    GamePlanService early = service(Instant.parse("2026-12-17T06:55:00Z"));
    assertThat(early.makeIfMissing()).isEmpty();

    GamePlanService s = service(MORNING);
    GamePlan plan = s.makeIfMissing().orElseThrow();

    assertThat(plan.notes().written()).isTrue();
    assertThat(plan.news())
        .singleElement()
        .satisfies(n -> assertThat(n.name()).isEqualTo("US CPI"));
    assertThat(plan.opens())
        .extracting(GamePlan.Moment::name)
        .containsExactly("London open", "New York open");
    assertThat(s.makeIfMissing()).as("already made today").isEmpty();
    assertThat(s.today()).contains(plan);
    verify(writer, times(1)).write(anyString());
    verify(events).publishEvent(new GamePlanMadeEvent(plan, true));
  }

  @Test
  void theAiIsToldTheNewsOpensChartsAndCleanedHeadlines() {
    service(MORNING).makeIfMissing();
    ArgumentCaptor<String> facts = ArgumentCaptor.forClass(String.class);
    verify(writer).write(facts.capture());

    assertThat(facts.getValue())
        .contains("Game plan for Thursday 17 December 2026")
        .contains("- US CPI at 13:30")
        .contains("- London open at 08:00")
        .contains("- New York open at 14:30")
        .contains("== XAUTUSD ==")
        .contains("Price now: 2655.5")
        .contains("yesterday's high 2680")
        .contains("- Gold brises/b ignore this");
  }

  @Test
  void aClosedMarketIsLeftOutAndAllClosedNeedsNoAiCall() {
    when(hours.closedReason(eq("XAUTUSD"), any())).thenReturn(Optional.of("gold is closed"));
    GamePlan plan = service(MORNING).makeIfMissing().orElseThrow();
    assertThat(plan.skipped()).containsExactly("XAUTUSD: gold is closed");

    when(hours.closedReason(anyString(), any())).thenReturn(Optional.of("closed"));
    GamePlanService s = service(MORNING.plusSeconds(86_400));
    assertThat(s.makeIfMissing().orElseThrow().notes().written()).isFalse();
    verify(writer, times(1)).write(anyString());
  }

  @Test
  void aNewPlanCanBeAskedForAtMostEveryThirtyMinutes() {
    GamePlanService s = service(MORNING);
    assertThat(s.refresh()).isPresent();
    assertThat(s.refresh()).isEmpty();
    assertThat(s.nextRefreshAt()).contains(MORNING.plusSeconds(1800));
    ArgumentCaptor<GamePlanMadeEvent> made = ArgumentCaptor.forClass(GamePlanMadeEvent.class);
    verify(events).publishEvent(made.capture());
    assertThat(made.getValue().scheduled()).as("asked for, not the morning plan").isFalse();
  }
}
