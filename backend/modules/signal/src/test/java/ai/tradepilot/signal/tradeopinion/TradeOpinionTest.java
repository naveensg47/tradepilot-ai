package ai.tradepilot.signal.tradeopinion;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.analysis.tradeopinion.TradeOpinionNotes;
import ai.tradepilot.analysis.tradeopinion.TradeOpinionWriter;
import ai.tradepilot.analysis.tradeopinion.TradeVerdict;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.exchange.ExchangeOwner;
import ai.tradepilot.context.MarketContextService;
import ai.tradepilot.context.calendar.EventCalendar;
import ai.tradepilot.marketdata.CandleRepository;
import ai.tradepilot.signal.ailed.MultiFrameView;
import ai.tradepilot.signal.basis.StrategyBasis;
import ai.tradepilot.signal.basis.StrategyBasisReader;
import ai.tradepilot.signal.flow.OrderFlowCheck;
import ai.tradepilot.signal.levelcalls.LevelOutlookBrief;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** Unit tests of the opinions on rule trades (ADR-0175): the facts and the job. */
class TradeOpinionTest {

  private static final UUID OWNER = UUID.fromString("11111111-1111-1111-1111-111111111111");
  private static final Instant NOW = Instant.parse("2026-12-29T10:00:30Z");
  private static final TradeOpinionSettings SETTINGS =
      new TradeOpinionSettings(true, Duration.ofHours(1), Duration.ofMinutes(5));
  private static final RuleTrade TRADE =
      new RuleTrade(
          7,
          70,
          "XAUTUSD",
          Direction.SHORT,
          "SWING",
          NOW.minusSeconds(20),
          new BigDecimal("4000.0"),
          new BigDecimal("4020"),
          new BigDecimal("3960"));

  private final TradeOpinionRepository opinions = mock(TradeOpinionRepository.class);
  private final TradeOpinionWriter writer = mock(TradeOpinionWriter.class);
  private final StrategyBasisReader basis = mock(StrategyBasisReader.class);
  private final MultiFrameView frames = mock(MultiFrameView.class);
  private final CandleRepository candles = mock(CandleRepository.class);

  @Test
  void showsTheTradeItsRuleAndNamesAMissingPart() {
    when(basis.byDecision(List.of(70L)))
        .thenReturn(
            Map.of(
                70L,
                StrategyBasis.of(
                    SetupType.MULTI_DAY_BREAKOUT,
                    StrategyBasis.Origin.FIXED_RULE,
                    "Closed below the 5-day low.")));
    when(frames.describe(anyString(), any())).thenThrow(new IllegalStateException("down"));

    assertThat(facts().write(TRADE, NOW))
        .contains("- side: sell, swing")
        .contains("- stop: 4020, 20 points from the entry")
        .contains("- target: 3960, 40 points from the entry")
        .contains("- name: 5-day breakout")
        .contains("- its signal: Closed below the 5-day low.")
        .contains("The bigger charts:\n- could not be read just now");
  }

  @Test
  void asksOnceAndStoresTheAnswerOrTheReasonThereIsNone() {
    when(opinions.next(eq(OWNER), any(), any())).thenReturn(Optional.of(TRADE));
    when(writer.write(anyString()))
        .thenReturn(new TradeOpinionNotes(TradeVerdict.UNSURE, "a", "b", "c", null, null))
        .thenReturn(TradeOpinionNotes.unavailable("Daily AI budget used", null));
    TradeOpinionService service = service(SETTINGS, ExchangeOwner.of(OWNER));

    service.run();
    service.run();

    verify(opinions, times(2))
        .next(OWNER, NOW.minus(Duration.ofHours(1)), NOW.minus(Duration.ofMinutes(5)));
    ArgumentCaptor<TradeOpinion> saved = ArgumentCaptor.forClass(TradeOpinion.class);
    verify(opinions, times(2)).save(saved.capture(), anyString(), anyString());
    assertThat(saved.getAllValues())
        .extracting(o -> o.notes().written())
        .containsExactly(true, false);
    assertThat(saved.getAllValues()).extracting(TradeOpinion::tradeId).containsOnly(7L);
  }

  @Test
  void switchedOffWithoutAnOwnerOrBrokenItNeverThrows() {
    service(
            new TradeOpinionSettings(false, Duration.ofHours(1), Duration.ofMinutes(5)),
            ExchangeOwner.of(OWNER))
        .run();
    service(SETTINGS, ExchangeOwner.none()).run();
    verifyNoInteractions(opinions, writer);

    when(opinions.next(any(), any(), any())).thenThrow(new IllegalStateException("db down"));
    assertThatCode(service(SETTINGS, ExchangeOwner.of(OWNER))::run).doesNotThrowAnyException();
  }

  private TradeOpinionFacts facts() {
    when(candles.findLatest(anyString(), any(), any(), anyInt())).thenReturn(List.of());
    return new TradeOpinionFacts(
        basis,
        candles,
        frames,
        mock(LevelOutlookBrief.class),
        mock(MarketContextService.class),
        OrderFlowCheck.off(),
        mock(EventCalendar.class));
  }

  private TradeOpinionService service(TradeOpinionSettings settings, ExchangeOwner owner) {
    return new TradeOpinionService(
        opinions, facts(), writer, settings, owner, Clock.fixed(NOW, ZoneOffset.UTC));
  }
}
