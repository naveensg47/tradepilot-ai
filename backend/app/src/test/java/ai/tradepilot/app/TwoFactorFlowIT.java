package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.nio.ByteBuffer;
import java.time.Instant;
import java.util.List;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Two-step sign-in through the HTTP API (ADR-0053): set up, confirm, sign in with password then
 * code, and check that the code step is public while the settings endpoints are not. Codes are
 * computed here independently of the production class, the way a phone would.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(
    properties = "tradepilot.security.two-factor.key=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=")
@AutoConfigureMockMvc
@Import(PostgresTestContainer.class)
class TwoFactorFlowIT {

  private static final String CREDENTIALS =
      "{\"email\":\"twostep@example.com\",\"password\":\"correct horse battery\"}";

  @Autowired private MockMvc mvc;

  @Test
  void passwordThenCode() throws Exception {
    mvc.perform(json("/api/v1/auth/signup", CREDENTIALS)).andExpect(status().isCreated());
    String access = JsonPath.read(body(json("/api/v1/auth/login", CREDENTIALS)), "$.accessToken");

    mvc.perform(get("/api/v1/auth/two-factor")).andExpect(status().isUnauthorized());
    mvc.perform(get("/api/v1/auth/two-factor").header("Authorization", "Bearer " + access))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.available").value(true))
        .andExpect(jsonPath("$.enabled").value(false));

    String setup =
        body(post("/api/v1/auth/two-factor/setup").header("Authorization", "Bearer " + access));
    byte[] secret = base32(JsonPath.read(setup, "$.secret"));
    long step = Instant.now().getEpochSecond() / 30;

    String enabled =
        body(
            json("/api/v1/auth/two-factor/enable", "{\"code\":\"" + code(secret, step) + "\"}")
                .header("Authorization", "Bearer " + access));
    List<String> recovery = JsonPath.read(enabled, "$.recoveryCodes");
    assertThat(recovery).hasSize(10);

    String challenged = body(json("/api/v1/auth/login", CREDENTIALS));
    assertThat(JsonPath.<Boolean>read(challenged, "$.codeRequired")).isTrue();
    String challenge = JsonPath.read(challenged, "$.challenge");

    mvc.perform(
            json(
                "/api/v1/auth/login/code",
                "{\"challenge\":\"" + challenge + "\",\"code\":\"" + code(secret, step) + "\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("INVALID_CODE"));
    mvc.perform(
            json(
                "/api/v1/auth/login/code",
                "{\"challenge\":\"" + challenge + "\",\"code\":\"" + recovery.get(0) + "\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.accessToken").isNotEmpty());
  }

  private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder json(
      String path, String content) {
    return post(path).contentType(MediaType.APPLICATION_JSON).content(content);
  }

  private String body(org.springframework.test.web.servlet.RequestBuilder request)
      throws Exception {
    return mvc.perform(request)
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  /** RFC 6238 code for a step, as an authenticator app computes it. */
  private static String code(byte[] secret, long step) throws Exception {
    Mac mac = Mac.getInstance("HmacSHA1");
    mac.init(new SecretKeySpec(secret, "HmacSHA1"));
    byte[] hash = mac.doFinal(ByteBuffer.allocate(8).putLong(step).array());
    int offset = hash[hash.length - 1] & 0x0f;
    int value = ByteBuffer.wrap(hash, offset, 4).getInt() & 0x7fffffff;
    return "%06d".formatted(value % 1_000_000);
  }

  /** RFC 4648 Base32 decode. */
  private static byte[] base32(String text) {
    String alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    ByteBuffer out = ByteBuffer.allocate(text.length() * 5 / 8);
    int buffer = 0;
    int bits = 0;
    for (char c : text.toCharArray()) {
      buffer = (buffer << 5) | alphabet.indexOf(c);
      bits += 5;
      if (bits >= 8) {
        out.put((byte) (buffer >> (bits - 8)));
        bits -= 8;
      }
    }
    return out.array();
  }
}
