package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * End-to-end discipline layer through the HTTP API against a real database (Flyway V7-V10): status,
 * "tighten now, loosen tomorrow", the kill switch without an exchange key, the resume request and
 * the event calendar's running-blackout protection.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestContainer.class)
class DisciplineFlowIT {

  @Autowired private MockMvc mvc;
  @Autowired private JdbcTemplate jdbc;

  @Test
  void statusSettingsKillResumeAndCalendar() throws Exception {
    String bearer = "Bearer " + signUpAndLogIn("discipline@example.com");

    // Live prices are off in tests, so the watchdog pauses entries.
    mvc.perform(get("/api/v1/autopilot/status").header("Authorization", bearer))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.mode").value("PAPER"))
        .andExpect(jsonPath("$.state").value("PAUSED"))
        .andExpect(jsonPath("$.keepAwake.state").value("SWITCHED_OFF"))
        .andExpect(jsonPath("$.meters.maxTrades").value(4));

    // Tightening applies now (200); loosening waits for the reset (202).
    mvc.perform(
            put("/api/v1/discipline")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"values\":{\"dailyLossPct\":2}}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.tightened[0]").value("dailyLossPct"));
    mvc.perform(
            put("/api/v1/discipline")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"values\":{\"maxTradesPerDay\":6}}"))
        .andExpect(status().isAccepted())
        .andExpect(jsonPath("$.settings[1].value").value("4"))
        .andExpect(jsonPath("$.settings[1].pendingValue").value("6"))
        .andExpect(jsonPath("$.settings[1].whole").value(true))
        .andExpect(jsonPath("$.settings[1].standard").value("4"));
    // R04: tightening another limit keeps the waiting change; a fractional count is refused.
    mvc.perform(
            put("/api/v1/discipline")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"values\":{\"riskPct\":2}}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.settings[1].pendingValue").value("6"));
    mvc.perform(
            put("/api/v1/discipline")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"values\":{\"maxTradesPerDay\":2.5}}"))
        .andExpect(status().isBadRequest());
    mvc.perform(
            put("/api/v1/discipline")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"values\":{\"riskPct\":60}}"))
        .andExpect(status().isBadRequest());

    // Resume without a kill is refused; the kill holds even without an exchange key.
    mvc.perform(post("/api/v1/autopilot/resume").header("Authorization", bearer))
        .andExpect(status().isConflict());
    mvc.perform(post("/api/v1/autopilot/kill").header("Authorization", bearer))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.failures.length()").value(0))
        .andExpect(
            jsonPath("$.resumeInfo")
                .value(org.hamcrest.Matchers.containsString("Personal trading paused")));
    mvc.perform(post("/api/v1/autopilot/resume").header("Authorization", bearer))
        .andExpect(status().isAccepted())
        .andExpect(jsonPath("$.state").value("KILLED"))
        .andExpect(jsonPath("$.resumeAt").isNotEmpty());

    // A high-impact event in 10 minutes is in its pause window and cannot be removed.
    String soon = java.time.Instant.now().plusSeconds(600).toString();
    String created =
        mvc.perform(
                post("/api/v1/calendar/events")
                    .header("Authorization", bearer)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        "{\"title\":\"US CPI\",\"eventTime\":\""
                            + soon
                            + "\",\"impact\":\"HIGH\"}"))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    Number id = JsonPath.read(created, "$.id");
    mvc.perform(delete("/api/v1/calendar/events/" + id).header("Authorization", bearer))
        .andExpect(status().isConflict());

    Integer events =
        jdbc.queryForObject(
            "SELECT count(*) FROM discipline_event WHERE event_type IN ('KILL', 'RESUME_REQUESTED',"
                + " 'SETTING_TIGHTENED', 'SETTING_PENDING')"
                + " AND user_id = (SELECT id FROM app_user WHERE email = ?)",
            Integer.class,
            "discipline@example.com");
    // KILL, RESUME_REQUESTED, two tightenings (daily loss, risk) and one pending loosening.
    assertThat(events).isEqualTo(5);
  }

  /** ADR-0132: the preview changes nothing; picking tightens now and leaves the rest waiting. */
  @Test
  void aTradingMoodIsPreviewedThenPicked() throws Exception {
    String bearer = "Bearer " + signUpAndLogIn("mood@example.com");

    mvc.perform(get("/api/v1/discipline/mood").header("Authorization", bearer))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.current").isEmpty())
        .andExpect(jsonPath("$.moods[1].key").value("BALANCED"))
        .andExpect(jsonPath("$.moods[1].changes.length()").value(3));
    mvc.perform(get("/api/v1/discipline").header("Authorization", bearer))
        .andExpect(jsonPath("$.settings[1].pendingValue").isEmpty());

    mvc.perform(
            put("/api/v1/discipline/mood")
                .header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"mood\":\"BALANCED\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.current").value("BALANCED"))
        .andExpect(jsonPath("$.waiting").value(true))
        .andExpect(jsonPath("$.risk.bestSetup").value("2"))
        .andExpect(jsonPath("$.moods[1].changes.length()").value(0));
    mvc.perform(get("/api/v1/discipline").header("Authorization", bearer))
        .andExpect(jsonPath("$.settings[1].value").value("4"))
        .andExpect(jsonPath("$.settings[1].pendingValue").value("6"));
  }

  @Test
  void autopilotEndpointsNeedASignedInUser() throws Exception {
    mvc.perform(post("/api/v1/autopilot/kill")).andExpect(status().isUnauthorized());
    mvc.perform(get("/api/v1/discipline")).andExpect(status().isUnauthorized());
    mvc.perform(get("/api/v1/discipline/mood")).andExpect(status().isUnauthorized());
  }

  /** Signs up and returns an access token. */
  private String signUpAndLogIn(String email) throws Exception {
    String credentials = "{\"email\":\"" + email + "\",\"password\":\"correct horse battery\"}";
    mvc.perform(
            post("/api/v1/auth/signup")
                .contentType(MediaType.APPLICATION_JSON)
                .content(credentials))
        .andExpect(status().isCreated());
    String login =
        mvc.perform(
                post("/api/v1/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(credentials))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return JsonPath.read(login, "$.accessToken");
  }
}
