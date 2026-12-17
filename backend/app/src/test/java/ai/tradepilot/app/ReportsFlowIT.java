package ai.tradepilot.app;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * The Reports endpoints over HTTP against real PostgreSQL (ADR-0055): every report query runs
 * against the real schema, and a new account gets an empty report and "not yet" for go-live.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestContainer.class)
class ReportsFlowIT {

  private static final String CREDENTIALS =
      "{\"email\":\"reports@example.com\",\"password\":\"correct horse battery\"}";

  @Autowired private MockMvc mvc;

  @Test
  void emptyAccountHasAnEmptyReportAndIsNotReady() throws Exception {
    mvc.perform(
            post("/api/v1/auth/signup")
                .contentType(MediaType.APPLICATION_JSON)
                .content(CREDENTIALS))
        .andExpect(status().isCreated());
    String login =
        mvc.perform(
                post("/api/v1/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(CREDENTIALS))
            .andReturn()
            .getResponse()
            .getContentAsString();
    String bearer = "Bearer " + JsonPath.read(login, "$.accessToken");

    mvc.perform(get("/api/v1/reports/performance?period=all").header("Authorization", bearer))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.trades").value(0))
        .andExpect(jsonPath("$.discipline.tradesPastARule").value(0))
        // R10: a new account is in paper mode; the report says so and knows no fees as unknown.
        .andExpect(jsonPath("$.mode").value("PAPER"))
        .andExpect(jsonPath("$.feesUnknown").value(0));
    mvc.perform(get("/api/v1/reports/performance?period=year").header("Authorization", bearer))
        .andExpect(status().isBadRequest());
    mvc.perform(get("/api/v1/reports/go-live").header("Authorization", bearer))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.ready").value(false))
        .andExpect(jsonPath("$.checks.length()").value(7));
    mvc.perform(get("/api/v1/reports/go-live")).andExpect(status().isUnauthorized());

    // What-if (ADR-0058): reads the shared calls and the trade tables; empty here.
    mvc.perform(get("/api/v1/reports/what-if?days=14").header("Authorization", bearer))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.days").value(14))
        .andExpect(jsonPath("$.finishedCalls").value(0))
        .andExpect(jsonPath("$.scenarios[0].key").value("every"))
        .andExpect(
            jsonPath("$.findings[0]").value(org.hamcrest.Matchers.containsString("too few")));
    mvc.perform(get("/api/v1/reports/what-if?days=0").header("Authorization", bearer))
        .andExpect(status().isBadRequest());

    // Close trace (R11): reads only; bad hours or instrument are refused.
    mvc.perform(get("/api/v1/reports/close-trace?hours=24").header("Authorization", bearer))
        .andExpect(status().isOk());
    mvc.perform(get("/api/v1/reports/close-trace?hours=73").header("Authorization", bearer))
        .andExpect(status().isBadRequest());
    mvc.perform(get("/api/v1/reports/close-trace?symbol=bad;sym").header("Authorization", bearer))
        .andExpect(status().isBadRequest());

    // AI vs code baseline (R16): out-of-range days refused, sign-in needed. The report itself is
    // covered by BaselineComparisonServiceTest: other ITs share this database and seed decisions
    // with a placeholder skip reason ('TEST') that no decision reader can map.
    mvc.perform(get("/api/v1/reports/ai-baseline?days=31").header("Authorization", bearer))
        .andExpect(status().isBadRequest());
    mvc.perform(get("/api/v1/reports/ai-baseline?days=7")).andExpect(status().isUnauthorized());

    // Execution quality and opportunity funnel (ADR-0063, Phase A): empty account, empty numbers.
    mvc.perform(get("/api/v1/reports/execution?period=week").header("Authorization", bearer))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.sent").value(0))
        .andExpect(jsonPath("$.fillRatePct").doesNotExist())
        // R10: paper mode sends no orders, so the numbers are "not applicable", not zero.
        .andExpect(jsonPath("$.mode").value("PAPER"))
        .andExpect(jsonPath("$.ordersApplicable").value(false))
        .andExpect(jsonPath("$.filledFromEarlier").value(0));
    mvc.perform(get("/api/v1/reports/execution?period=year").header("Authorization", bearer))
        .andExpect(status().isBadRequest());
    mvc.perform(get("/api/v1/reports/funnel?period=all").header("Authorization", bearer))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.steps[0].key").value("READS"))
        .andExpect(jsonPath("$.steps[0].total").value(0))
        .andExpect(jsonPath("$.steps.length()").value(8));
    mvc.perform(post("/api/v1/reports/map-replay?days=0").header("Authorization", bearer))
        .andExpect(status().isBadRequest());
  }

  @Autowired private tools.jackson.databind.json.JsonMapper jsonMapper;

  /**
   * IR-09: through the app's own JSON mapper, a replayed trade's prices and money are decimal
   * strings, as {@code ReplayTrade} in the frontend says. This test pinned the Sprint 00 finding
   * B00-18 (numbers) until the contract was fixed.
   */
  @Test
  void replayPricesAreDecimalStrings() {
    var amount = new java.math.BigDecimal("12.34");
    var trade =
        new ai.tradepilot.backtest.dayreplay.DayTrade(
            1,
            "LONG",
            "CLOSED",
            amount,
            amount,
            amount,
            amount,
            amount,
            "TEST",
            java.time.Instant.EPOCH,
            null,
            null,
            null);
    var json = jsonMapper.valueToTree(trade);
    org.assertj.core.api.Assertions.assertThat(json.get("plannedEntry").asString())
        .isEqualTo("12.34");
    org.assertj.core.api.Assertions.assertThat(json.get("pnl").isString()).isTrue();
    org.assertj.core.api.Assertions.assertThat(json.get("openedAt").isNull()).isTrue();
  }
}
