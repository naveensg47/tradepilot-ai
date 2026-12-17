package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.notification.DeliveryReceipt;
import ai.tradepilot.notification.DeliveryReceipt.Part;
import ai.tradepilot.notification.feed.FeedSource;
import ai.tradepilot.notification.feed.ReceiptStore;
import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * R13 against real PostgreSQL and HTTP: only the account whose phone gets the alerts (the exchange
 * owner here) may change them or send a test; delivery receipts survive in the database. Synthetic
 * accounts; Telegram is not set up, so nothing is sent.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = "tradepilot.trading.exchange-owner-id=" + AlertAccountIT.OWNER)
@AutoConfigureMockMvc
@Import(PostgresTestContainer.class)
class AlertAccountIT {

  static final String OWNER = "00000000-0000-0000-0000-0000000000c3";
  private static final String PASSWORD = "correct horse battery";

  @Autowired private MockMvc mvc;
  @Autowired private JdbcClient jdbc;
  @Autowired private PasswordEncoder encoder;
  @Autowired private ReceiptStore receipts;

  @Test
  void onlyTheAlertAccountChangesAlertsOrSendsATest() throws Exception {
    jdbc.sql(
            "INSERT INTO app_user (id, email, password_hash, role, status, created_at)"
                + " VALUES (:id, 'alert-owner@example.com', :hash, 'USER', 'ACTIVE', now())"
                + " ON CONFLICT DO NOTHING")
        .param("id", UUID.fromString(OWNER))
        .param("hash", encoder.encode(PASSWORD))
        .update();
    String owner = "Bearer " + logIn("alert-owner@example.com");
    String other = "Bearer " + signUpAndLogIn("alert-other@example.com");
    String body = "{\"values\":{\"readyArmed\":true}}";

    mvc.perform(get("/api/v1/alerts/settings").header("Authorization", other))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.canChange").value(false))
        .andExpect(jsonPath("$.setup.botTokenSet").value(false));
    mvc.perform(
            put("/api/v1/alerts/settings")
                .header("Authorization", other)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isForbidden());
    mvc.perform(post("/api/v1/alerts/test").header("Authorization", other))
        .andExpect(status().isForbidden());

    mvc.perform(get("/api/v1/alerts/settings").header("Authorization", owner))
        .andExpect(jsonPath("$.canChange").value(true));
    mvc.perform(
            put("/api/v1/alerts/settings")
                .header("Authorization", owner)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.alerts[?(@.key=='readyArmed')].enabled").value(true));
    mvc.perform(
            put("/api/v1/alerts/settings")
                .header("Authorization", owner)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"values\":{\"nope\":true}}"))
        .andExpect(status().isBadRequest());
    mvc.perform(post("/api/v1/alerts/test").header("Authorization", owner))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("TELEGRAM")));
  }

  @Test
  void aReceiptIsStoredReadBackAndForgotten() {
    long row = 987_654_321L;
    assertThat(receipts.load(FeedSource.TRADE_STEPS, row).attempts()).isZero();

    receipts.save(FeedSource.TRADE_STEPS, row, DeliveryReceipt.of(List.of(Part.PHOTO)), 2);
    ReceiptStore.Stored back = receipts.load(FeedSource.TRADE_STEPS, row);
    assertThat(back.receipt().delivered()).containsExactly(Part.PHOTO);
    assertThat(back.attempts()).isEqualTo(2);

    receipts.save(
        FeedSource.TRADE_STEPS, row, DeliveryReceipt.of(List.of(Part.PHOTO, Part.TEXT)), 3);
    assertThat(receipts.load(FeedSource.TRADE_STEPS, row).receipt().delivered())
        .containsExactlyInAnyOrder(Part.PHOTO, Part.TEXT);
    assertThat(receipts.load(FeedSource.REVIEWS, row).attempts()).as("per source").isZero();

    receipts.clear(FeedSource.TRADE_STEPS, row);
    assertThat(receipts.load(FeedSource.TRADE_STEPS, row).receipt().delivered()).isEmpty();
  }

  /** Signs up an account and logs it in. */
  private String signUpAndLogIn(String email) throws Exception {
    mvc.perform(
            post("/api/v1/auth/signup")
                .contentType(MediaType.APPLICATION_JSON)
                .content(credentials(email)))
        .andExpect(status().isCreated());
    return logIn(email);
  }

  /** Logs an account in and returns its access token. */
  private String logIn(String email) throws Exception {
    String login =
        mvc.perform(
                post("/api/v1/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(credentials(email)))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return JsonPath.read(login, "$.accessToken");
  }

  private static String credentials(String email) {
    return "{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}";
  }
}
