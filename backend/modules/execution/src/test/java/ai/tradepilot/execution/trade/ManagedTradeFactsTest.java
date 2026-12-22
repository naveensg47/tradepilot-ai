package ai.tradepilot.execution.trade;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.execution.manager.ExitPlan;
import ai.tradepilot.execution.manager.InMemoryTradeManagementRepository;
import ai.tradepilot.execution.manager.ManagementStage;
import ai.tradepilot.execution.manager.TradeManagement;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** What the AI is told about the trader's running trades (ADR-0125). */
class ManagedTradeFactsTest {

  private static final Instant AT = Instant.parse("2026-12-22T09:00:00Z");
  private static final UUID ME = UUID.randomUUID();

  private final InMemoryTradeRepository trades = new InMemoryTradeRepository();
  private final InMemoryTradeManagementRepository plans = new InMemoryTradeManagementRepository();
  private final ManagedTradeFacts facts = new ManagedTradeFacts(trades, plans);

  @Test
  void givesTheStopWhereItIsNowAndTheTestnetGap() {
    ManagedTrade t = save(1, ME, "BTCUSD");
    trades.update(t.opened(4, new BigDecimal("96010"), AT));
    trades.recordPriceShift(t.id(), new BigDecimal("-40.0"));
    plans.save(breakEven(t.id()));

    assertThat(facts.describe(ME, "BTCUSD"))
        .isEqualTo(
            "- LONG opened at 96010, stop now 96096, target 1 97000, final target 98000,"
                + " stage BREAK_EVEN. Practice account; its prices are 40 points below the real"
                + " market's\n");
  }

  @Test
  void aTradeNotFilledYetSaysSo() {
    save(1, ME, "BTCUSD");

    assertThat(facts.describe(ME, "BTCUSD"))
        .startsWith("- LONG waiting to be filled at 96000, stop now 95000, final target 98000");
  }

  @Test
  void leavesOutOtherMarketsAndOtherPeople() {
    save(1, ME, "XAUTUSD");
    save(2, UUID.randomUUID(), "BTCUSD");

    assertThat(facts.describe(ME, "BTCUSD")).isEmpty();
  }

  /** Saves a trade waiting for its entry. */
  private ManagedTrade save(long check, UUID user, String symbol) {
    return trades
        .insert(
            new ManagedTrade(
                null,
                check,
                9,
                user,
                symbol,
                Direction.LONG,
                TradeStatus.WAITING_FOR_ENTRY,
                "tp-" + check,
                null,
                4,
                0,
                new BigDecimal("0.001"),
                new BigDecimal("96000"),
                new BigDecimal("95000"),
                new BigDecimal("98000"),
                null,
                null,
                null,
                null,
                new BigDecimal("1.5"),
                null,
                null,
                null,
                null,
                AT,
                AT,
                null,
                null,
                AT))
        .orElseThrow();
  }

  /** The manager's state after target 1. */
  private static TradeManagement breakEven(long id) {
    return new TradeManagement(
        id,
        Timeframe.H1,
        new BigDecimal("97000"),
        null,
        new BigDecimal("400"),
        ExitPlan.STANDARD,
        ManagementStage.BREAK_EVEN,
        new BigDecimal("96096"),
        4,
        new BigDecimal("96500"),
        0,
        AT,
        null,
        null,
        null,
        null,
        null,
        null,
        0,
        AT);
  }
}
