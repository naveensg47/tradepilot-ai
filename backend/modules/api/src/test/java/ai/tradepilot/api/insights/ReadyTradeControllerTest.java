package ai.tradepilot.api.insights;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.analysis.judge.ReadyTrade;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.signal.ailed.AiLedSettings;
import ai.tradepilot.signal.ailed.ArmedTrade;
import ai.tradepilot.signal.ailed.ReadyTradeBook;
import ai.tradepilot.signal.style.StyleChoice;
import ai.tradepilot.signal.style.TradingStyleService;
import ai.tradepilot.signal.style.TradingStyleSettings;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Web-layer tests of {@link ReadyTradeController} with a mocked book. */
class ReadyTradeControllerTest {

  private final ReadyTradeBook book = mock(ReadyTradeBook.class);
  private final AiLedSettings settings = mock(AiLedSettings.class);
  private final TradingStyleService styles = mock(TradingStyleService.class);
  private final MockMvc mvc =
      MockMvcBuilders.standaloneSetup(new ReadyTradeController(book, settings, styles)).build();

  @Test
  void longRetestWithoutCostsHasNoEstimate() {
    Instant at = Instant.EPOCH;
    var t =
        new ArmedTrade(
            1L,
            "BTCUSD",
            1,
            new ReadyTrade(
                Direction.LONG, SetupType.LIQUIDITY_SWEEP, 4, 100, 95, 112, 0, 0, 45, "test"),
            4,
            6,
            103,
            at,
            at.plusSeconds(90));
    var context = ReadyTradeView.contextFor(t, settings);
    org.junit.jupiter.api.Assertions.assertEquals("AT_OR_BELOW", context.triggerSense());
    org.junit.jupiter.api.Assertions.assertNull(context.netRiskReward());
    org.junit.jupiter.api.Assertions.assertEquals("104", context.chaseBoundary());
  }

  @Test
  void usesOneStyleSnapshotForTheBook() throws Exception {
    var t =
        new ArmedTrade(
            2L,
            "BTCUSD",
            2,
            new ReadyTrade(
                Direction.LONG,
                SetupType.LIQUIDITY_SWEEP,
                5,
                90000,
                89900,
                90200,
                90400,
                0,
                45,
                "test"),
            5,
            100,
            89980,
            Instant.EPOCH,
            Instant.EPOCH.plusSeconds(100));
    when(book.all()).thenReturn(List.of(t, t));
    when(styles.all()).thenReturn(List.of(new StyleChoice("BTCUSD", TradingStyle.SCALP, null)));
    when(styles.settings()).thenReturn(new TradingStyleSettings(TradingStyle.SCALP, null, null));
    when(settings.costOf("BTCUSD")).thenReturn(java.math.BigDecimal.valueOf(60));
    when(settings.minFirstTargetOf("BTCUSD")).thenReturn(java.math.BigDecimal.valueOf(100));
    when(settings.firstTargetFloorOf("BTCUSD")).thenReturn(java.math.BigDecimal.valueOf(120));
    mvc.perform(get("/api/v1/insights/ready-trades"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].shadowWindow.firstMinimum").value("120"))
        .andExpect(jsonPath("$[1].shadowWindow.limit").value("CHASE"));
    org.mockito.Mockito.verify(styles).all();
  }

  @Test
  void listsTheWaitingTradesOfOneInstrument() throws Exception {
    Instant at = Instant.parse("2026-12-11T14:15:00Z");
    when(settings.costOf("XAUTUSD")).thenReturn(java.math.BigDecimal.valueOf(3));
    when(book.waiting("XAUTUSD"))
        .thenReturn(
            List.of(
                new ArmedTrade(
                    3L,
                    "XAUTUSD",
                    41,
                    new ReadyTrade(
                        Direction.SHORT,
                        SetupType.LIQUIDITY_SWEEP,
                        4,
                        4035,
                        4041,
                        4027,
                        4020,
                        0,
                        45,
                        "Sell a rejection at yesterday's high."),
                    4,
                    6.5,
                    4030,
                    at,
                    at.plusSeconds(2700))));

    mvc.perform(get("/api/v1/insights/ready-trades?symbol=xautusd"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].shadowWindow.limit").value("NO_CONTEXT"))
        .andExpect(jsonPath("$[0].context.triggerSense").value("AT_OR_ABOVE"))
        .andExpect(jsonPath("$[0].context.chaseBoundary").value("4032.33333333"))
        .andExpect(jsonPath("$[0].context.netTargetPoints").value("5"))
        .andExpect(jsonPath("$[0].context.netRiskReward").value("0.56"))
        .andExpect(jsonPath("$[0].id").value(3))
        .andExpect(jsonPath("$[0].direction").value("SHORT"))
        .andExpect(jsonPath("$[0].triggerPrice").value("4035"))
        .andExpect(jsonPath("$[0].target3").value("0"))
        .andExpect(jsonPath("$[0].sourceDecisionId").value(41));
  }
}
