package ai.tradepilot.backtest.dayreplay;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * IR-09 (Sprint 00 B00-18): a replayed trade's prices and money reach the browser as plain decimal
 * strings, matching {@code ReplayTrade} in {@code frontend/src/api/dayReplayTypes.ts}.
 */
class DayTradeJsonTest {

  private final JsonMapper json = JsonMapper.builder().build();

  /** Every price and money field is a string, in plain form, and keeps its decimals. */
  @Test
  void pricesAndMoneyAreDecimalStrings() {
    DayTrade trade =
        new DayTrade(
            3,
            "SHORT",
            "CLOSED",
            new BigDecimal("2650.10"),
            new BigDecimal("2.6504E+3"),
            new BigDecimal("2662"),
            new BigDecimal("2641.5"),
            new BigDecimal("-0.000001"),
            "STOP_LOSS",
            Instant.parse("2026-12-14T09:00:00Z"),
            Instant.parse("2026-12-14T09:01:00Z"),
            Instant.parse("2026-12-14T10:00:00Z"),
            7L);

    JsonNode node = json.valueToTree(trade);

    assertThat(node.get("plannedEntry").isString()).isTrue();
    assertThat(node.get("plannedEntry").asString()).isEqualTo("2650.10");
    assertThat(node.get("entryPrice").asString()).isEqualTo("2650.4");
    assertThat(node.get("stopPrice").asString()).isEqualTo("2662");
    assertThat(node.get("exitPrice").asString()).isEqualTo("2641.5");
    assertThat(node.get("pnl").asString()).isEqualTo("-0.000001");
    assertThat(node.get("id").isNumber()).isTrue();
    assertThat(node.get("planId").isNumber()).isTrue();
  }

  /** A trade that never filled and is still open sends null, not "null" or 0. */
  @Test
  void missingValuesStayNull() {
    DayTrade trade =
        new DayTrade(
            4,
            "LONG",
            "WAITING_FOR_ENTRY",
            new BigDecimal("96000"),
            null,
            new BigDecimal("95000"),
            null,
            null,
            null,
            Instant.parse("2026-12-14T09:00:00Z"),
            null,
            null,
            null);

    JsonNode node = json.valueToTree(trade);

    assertThat(node.get("entryPrice").isNull()).isTrue();
    assertThat(node.get("exitPrice").isNull()).isTrue();
    assertThat(node.get("pnl").isNull()).isTrue();
    assertThat(node.get("planId").isNull()).isTrue();
    assertThat(node.get("plannedEntry").asString()).isEqualTo("96000");
  }
}
