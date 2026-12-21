package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.common.exchange.ExchangeAuthException;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.exchange.delta.DeltaKeys;
import com.jayway.jsonpath.JsonPath;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Delta key in Settings through the HTTP API (ADR-0057): saved encrypted, never echoed back, used
 * by the Delta adapter at once, rolled back when Delta refuses it, and removable. The exchange is
 * mocked, so no request leaves the test.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(
    properties = {
      "tradepilot.trading.exchange-owner-id=00000000-0000-0000-0000-000000000001",
      "tradepilot.security.two-factor.key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA="
    })
@AutoConfigureMockMvc
@Import(PostgresTestContainer.class)
class ExchangeKeyFlowIT {

  private static final String CREDENTIALS =
      "{\"email\":\"keys@example.com\",\"password\":\"correct horse battery\"}";
  private static final String KEY = "deltaKEYabcd1234";
  private static final String SECRET = "deltaSECRETsecretSECRET99";
  private static final String PATH = "/api/v1/settings/exchange-key";

  @Autowired private MockMvc mvc;
  @Autowired private JdbcClient jdbc;
  @Autowired private DeltaKeys deltaKeys;
  @MockitoBean private ExchangeGateway exchange;

  @Test
  void saveCheckUseAndRemove() throws Exception {
    mvc.perform(json(post("/api/v1/auth/signup"), CREDENTIALS)).andExpect(status().isCreated());
    jdbc.sql(
            "UPDATE app_user SET id = '00000000-0000-0000-0000-000000000001' WHERE email = 'keys@example.com'")
        .update();
    String login =
        mvc.perform(json(post("/api/v1/auth/login"), CREDENTIALS))
            .andReturn()
            .getResponse()
            .getContentAsString();
    String bearer = "Bearer " + JsonPath.read(login, "$.accessToken");

    mvc.perform(get(PATH)).andExpect(status().isUnauthorized());
    mvc.perform(get(PATH).header("Authorization", bearer))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.available").value(true))
        .andExpect(jsonPath("$.saved").value(false));

    when(exchange.getBalance(ExchangeVenue.TESTNET, "USD")).thenReturn(BigDecimal.TEN);
    String saved =
        mvc.perform(
                json(put(PATH), "{\"apiKey\":\"" + KEY + "\",\"apiSecret\":\"" + SECRET + "\"}")
                    .header("Authorization", bearer))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.check").value("ACCEPTED"))
            .andExpect(jsonPath("$.status.keyHint").value("1234"))
            .andExpect(jsonPath("$.status.source").value("SETTINGS"))
            .andReturn()
            .getResponse()
            .getContentAsString();
    assertThat(saved).doesNotContain(KEY).doesNotContain(SECRET);
    String stored =
        jdbc.sql("SELECT api_key_cipher || api_secret_cipher FROM exchange_api_key")
            .query(String.class)
            .single();
    assertThat(stored).doesNotContain(KEY).doesNotContain(SECRET);
    assertThat(deltaKeys.current().apiKey()).isEqualTo(KEY);
    assertThat(deltaKeys.source()).isEqualTo(DeltaKeys.Source.SETTINGS);

    when(exchange.getBalance(ExchangeVenue.TESTNET, "USD"))
        .thenThrow(new ExchangeAuthException("401", "bad_key"));
    mvc.perform(
            json(put(PATH), "{\"apiKey\":\"typoTYPO5678\",\"apiSecret\":\"" + SECRET + "\"}")
                .header("Authorization", bearer))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("REFUSED"));
    assertThat(deltaKeys.current().apiKey()).isEqualTo(KEY);

    jdbc.sql(
            "INSERT INTO trading_account (user_id, mode, changed_at) SELECT id, 'EXCHANGE', now() FROM app_user WHERE email = 'keys@example.com'")
        .update();
    mvc.perform(delete(PATH).header("Authorization", bearer))
        .andExpect(jsonPath("$.code").value("UNAVAILABLE"));
    assertThat(deltaKeys.current().apiKey()).isEqualTo(KEY);
    jdbc.sql(
            "UPDATE trading_account SET mode = 'PAPER' WHERE user_id = '00000000-0000-0000-0000-000000000001'")
        .update();

    mvc.perform(delete(PATH).header("Authorization", bearer))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.saved").value(false));
    assertThat(deltaKeys.source()).isNotEqualTo(DeltaKeys.Source.SETTINGS);
  }

  /** Adds a JSON body. */
  private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder json(
      org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
      String content) {
    return request.contentType(MediaType.APPLICATION_JSON).content(content);
  }
}
