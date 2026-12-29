package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Uploading Delta's Fill History, reading the report and deleting it (ADR-0160, Flyway V80),
 * through HTTP against PostgreSQL. Also checks that nobody else sees it and that it never becomes a
 * trade of the autopilot. The numbers are made up.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestContainer.class)
class OwnTradesFlowIT {

  private static final String URL = "/api/v1/journal/own-trades";

  private static final String FILLS =
      "Time,Contract,Fill Type,Filled Qty,Exec.Price,Value,Fill ID,Side,Fees paid,Order ID\\n"
          + "2026-01-05 10:05:00.5+05:30 IST Asia/Kolkata,BTCUSD,normal,1000,50010,1,f2,sell,1,o2\\n"
          + "2026-01-05 10:00:00.5+05:30 IST Asia/Kolkata,BTCUSD,normal,1000,50000,1,f1,buy,1,o1";

  private static final String ASSETS =
      "Asset Symbol,Amount with GST,Balance,Transaction type,Contract/Fund,Date\\n"
          + "USD,1000,1000,deposit,,2026-01-05 09:00:00.5+05:30 IST Asia/Kolkata";

  @Autowired private MockMvc mvc;
  @Autowired private JdbcTemplate jdbc;

  @Test
  void uploadReadAndDelete() throws Exception {
    String mine = signUp("own-trades@example.com");
    String other = signUp("own-trades-other@example.com");
    Integer autopilotTrades = countTrades();

    mvc.perform(get(URL)).andExpect(status().isUnauthorized());
    mvc.perform(get(URL).header("Authorization", mine)).andExpect(status().isNoContent());
    mvc.perform(upload(mine, "not,a,history")).andExpect(status().isBadRequest());

    mvc.perform(upload(mine, FILLS))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totals.net").value(8.0))
        .andExpect(jsonPath("$.splits.SIDE[0].key").value("LONG"));
    // The same kind again replaces the first file.
    mvc.perform(upload(mine, FILLS.replace("50010", "50020"))).andExpect(status().isOk());

    mvc.perform(get(URL).header("Authorization", mine))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.totals.trades").value(1))
        .andExpect(jsonPath("$.totals.net").value(18.0));
    mvc.perform(get(URL).header("Authorization", other)).andExpect(status().isNoContent());
    mvc.perform(delete(URL).header("Authorization", other)).andExpect(status().isNoContent());
    mvc.perform(get(URL).header("Authorization", mine)).andExpect(status().isOk());
    assertThat(countTrades()).isEqualTo(autopilotTrades);

    // The replay with the app's limits needs the balance, then uses this user's own settings.
    mvc.perform(get(URL + "/with-rules").header("Authorization", other))
        .andExpect(status().isNoContent());
    mvc.perform(get(URL + "/with-rules").header("Authorization", mine))
        .andExpect(status().isBadRequest());
    mvc.perform(upload(mine, ASSETS)).andExpect(status().isOk());
    mvc.perform(get(URL + "/with-rules").header("Authorization", mine))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.limits.maxTradesPerDay").value(4))
        .andExpect(jsonPath("$.actual.net").value(18.0))
        // 5 times the balance of 1,000 instead of 50,000.
        .andExpect(jsonPath("$.withRules.net").value(1.8))
        .andExpect(jsonPath("$.steps[0].rule").value("SIZE"));

    mvc.perform(delete(URL).header("Authorization", mine)).andExpect(status().isNoContent());
    mvc.perform(get(URL).header("Authorization", mine)).andExpect(status().isNoContent());
  }

  /** Rows in the autopilot's trade table. */
  private Integer countTrades() {
    return jdbc.queryForObject("SELECT count(*) FROM trade", Integer.class);
  }

  /** An upload of one file; line breaks are written as {@code \n} inside the JSON text. */
  private static MockHttpServletRequestBuilder upload(String bearer, String file) {
    return post(URL)
        .header("Authorization", bearer)
        .contentType(MediaType.APPLICATION_JSON)
        .content("{\"files\":[\"" + file + "\"]}");
  }

  /** Signs up and logs in; returns the Authorization header value. */
  private String signUp(String email) throws Exception {
    String body = "{\"email\":\"" + email + "\",\"password\":\"correct horse battery\"}";
    mvc.perform(post("/api/v1/auth/signup").contentType(MediaType.APPLICATION_JSON).content(body))
        .andExpect(status().isCreated());
    String login =
        mvc.perform(
                post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(body))
            .andReturn()
            .getResponse()
            .getContentAsString();
    return "Bearer " + JsonPath.read(login, "$.accessToken");
  }
}
