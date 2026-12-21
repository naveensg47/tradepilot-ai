package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.signal.mylevels.UserLevelBook;
import com.jayway.jsonpath.JsonPath;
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
 * ADR-0111 against real PostgreSQL and HTTP: the exchange owner draws, moves and removes chart
 * levels (Flyway V64); the price watcher's book follows; any other account is refused.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = "tradepilot.trading.exchange-owner-id=" + UserLevelFlowIT.OWNER)
@AutoConfigureMockMvc
@Import(PostgresTestContainer.class)
class UserLevelFlowIT {

  static final String OWNER = "00000000-0000-0000-0000-0000000001e1";
  private static final String PASSWORD = "correct horse battery";

  @Autowired private MockMvc mvc;
  @Autowired private JdbcClient jdbc;
  @Autowired private PasswordEncoder encoder;
  @Autowired private UserLevelBook book;

  @Test
  void theOwnerDrawsMovesAndRemovesLevels() throws Exception {
    jdbc.sql(
            "INSERT INTO app_user (id, email, password_hash, role, status, created_at)"
                + " VALUES (:id, 'levels-owner@example.com', :hash, 'USER', 'ACTIVE', now())"
                + " ON CONFLICT DO NOTHING")
        .param("id", UUID.fromString(OWNER))
        .param("hash", encoder.encode(PASSWORD))
        .update();
    String owner = "Bearer " + logIn("levels-owner@example.com");
    String other = "Bearer " + signUpAndLogIn("levels-other@example.com");

    mvc.perform(get("/api/v1/levels").header("Authorization", other))
        .andExpect(status().isForbidden());

    String created =
        mvc.perform(
                post("/api/v1/levels")
                    .header("Authorization", owner)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        "{\"symbol\":\"xautusd\",\"price\":2650.50,\"note\":\"last week's high\"}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.symbol").value("XAUTUSD"))
            .andExpect(jsonPath("$.price").value("2650.5"))
            .andReturn()
            .getResponse()
            .getContentAsString();
    int id = JsonPath.read(created, "$.id");
    assertThat(book.levels("XAUTUSD")).hasSize(1);

    mvc.perform(
            post("/api/v1/levels")
                .header("Authorization", owner)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"symbol\":\"DOGEUSD\",\"price\":1}"))
        .andExpect(status().isBadRequest());

    mvc.perform(
            put("/api/v1/levels/" + id)
                .header("Authorization", owner)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"price\":2660,\"note\":null}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.price").value("2660"));
    mvc.perform(get("/api/v1/levels?symbol=XAUTUSD").header("Authorization", owner))
        .andExpect(jsonPath("$.length()").value(1))
        .andExpect(jsonPath("$[0].note").doesNotExist());

    mvc.perform(delete("/api/v1/levels/" + id).header("Authorization", owner))
        .andExpect(status().isNoContent());
    mvc.perform(delete("/api/v1/levels/" + id).header("Authorization", owner))
        .andExpect(status().isNotFound());
    assertThat(book.levels("XAUTUSD")).isEmpty();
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
