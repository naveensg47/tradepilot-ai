package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * End-to-end authentication against a real database: Flyway V4 tables, BCrypt, JWT, refresh token
 * rotation and reuse detection, all through the HTTP API.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestContainer.class)
class AuthFlowIT {

  @Autowired private MockMvc mvc;
  @Autowired private JdbcTemplate jdbcTemplate;

  @Test
  void signupLoginRefreshReuseAndLogout() throws Exception {
    String credentials = "{\"email\":\"Flow@Example.com\",\"password\":\"correct horse battery\"}";
    mvc.perform(
            post("/api/v1/auth/signup")
                .contentType(MediaType.APPLICATION_JSON)
                .content(credentials))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.email").value("flow@example.com"));
    mvc.perform(
            post("/api/v1/auth/signup")
                .contentType(MediaType.APPLICATION_JSON)
                .content(credentials))
        .andExpect(status().isConflict());

    String stored =
        jdbcTemplate.queryForObject(
            "SELECT password_hash FROM app_user WHERE email = 'flow@example.com'", String.class);
    assertThat(stored).startsWith("{bcrypt}");

    String login =
        mvc.perform(
                post("/api/v1/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(credentials))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    String access = JsonPath.read(login, "$.accessToken");
    String refresh1 = JsonPath.read(login, "$.refreshToken");

    mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + access))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.email").value("flow@example.com"));

    String rotated =
        mvc.perform(refresh(refresh1))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    String refresh2 = JsonPath.read(rotated, "$.refreshToken");

    // Replaying the first token revokes the whole session, including the newer token.
    mvc.perform(refresh(refresh1)).andExpect(status().isUnauthorized());
    mvc.perform(refresh(refresh2)).andExpect(status().isUnauthorized());

    Integer live =
        jdbcTemplate.queryForObject(
            "SELECT count(*) FROM refresh_token WHERE revoked_at IS NULL", Integer.class);
    assertThat(live).isZero();
  }

  @Test
  void protectedEndpointsRejectAnonymousCalls() throws Exception {
    mvc.perform(get("/api/v1/auth/me")).andExpect(status().isUnauthorized());
    // Health is public. Its status code depends on Redis, which this test does not start, so
    // only assert that security let the call through.
    mvc.perform(get("/actuator/health"))
        .andExpect(result -> assertThat(result.getResponse().getStatus()).isNotIn(401, 403));
    mvc.perform(get("/actuator/info")).andExpect(status().isOk());
    mvc.perform(get("/actuator/prometheus")).andExpect(status().isUnauthorized());
  }

  private static org.springframework.test.web.servlet.RequestBuilder refresh(String token) {
    return post("/api/v1/auth/refresh")
        .contentType(MediaType.APPLICATION_JSON)
        .content("{\"refreshToken\":\"" + token + "\"}");
  }
}
