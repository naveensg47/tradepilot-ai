package ai.tradepilot.app.security;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.user.auth.AuthConfiguration;
import ai.tradepilot.user.auth.AuthException;
import ai.tradepilot.user.auth.AuthService;
import ai.tradepilot.user.auth.AuthTokens;
import ai.tradepilot.user.auth.LoginResult;
import ai.tradepilot.user.web.AuthController;
import ai.tradepilot.user.web.AuthExceptionHandler;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Web-layer security test: the real filter chain, real JWT verification and the real auth
 * controller, with the service mocked so no database is needed. Proves which paths are public, that
 * forged or expired tokens are rejected, and that security headers are present.
 */
@WebMvcTest(controllers = {AuthController.class, SecurityConfigurationTest.ProbeController.class})
@Import({
  SecurityConfiguration.class,
  AuthConfiguration.class,
  AuthExceptionHandler.class,
  SecurityConfigurationTest.Probes.class,
  SecurityConfigurationTest.ProbeController.class
})
@TestPropertySource(
    properties = "tradepilot.security.jwt.secret=" + SecurityConfigurationTest.SECRET)
class SecurityConfigurationTest {

  static final String SECRET = "dGVzdC1vbmx5LWtleS10ZXN0LW9ubHkta2V5LXRlc3Qtb25seS1rZXktdGVzdC0x";

  @Autowired private MockMvc mvc;
  @Autowired private JwtEncoder jwtEncoder;
  @MockitoBean private AuthService authService;

  @Test
  void protectedEndpointNeedsAToken() throws Exception {
    mvc.perform(get("/api/v1/probe"))
        .andExpect(status().isUnauthorized())
        .andExpect(header().string("WWW-Authenticate", containsString("Bearer")));
  }

  @Test
  void validTokenIsAccepted() throws Exception {
    String token = token(jwtEncoder, "tradepilot", Instant.now().plusSeconds(300));

    mvc.perform(get("/api/v1/probe").header("Authorization", "Bearer " + token))
        .andExpect(status().isOk());
    mvc.perform(get("/api/v1/auth/me").header("Authorization", "Bearer " + token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.email").value("a@x.io"))
        .andExpect(jsonPath("$.roles[0]").value("USER"));
  }

  @Test
  void forgedExpiredOrForeignTokensAreRejected() throws Exception {
    JwtEncoder attacker =
        new NimbusJwtEncoder(
            new com.nimbusds.jose.jwk.source.ImmutableSecret<>(
                new SecretKeySpec(new byte[32], "HmacSHA256")));
    String forged = token(attacker, "tradepilot", Instant.now().plusSeconds(300));
    String expired = token(jwtEncoder, "tradepilot", Instant.now().minusSeconds(300));
    String foreignIssuer = token(jwtEncoder, "someone-else", Instant.now().plusSeconds(300));

    for (String bad : List.of(forged, expired, foreignIssuer, "not-a-jwt")) {
      mvc.perform(get("/api/v1/probe").header("Authorization", "Bearer " + bad))
          .andExpect(status().isUnauthorized());
    }
  }

  @Test
  void publicPathsNeedNoToken() throws Exception {
    mvc.perform(get("/api/v1/market/probe")).andExpect(status().isOk());

    given(authService.login(anyString(), anyString()))
        .willReturn(
            new LoginResult.SignedIn(
                new AuthTokens("access", Instant.now(), "refresh", Instant.now())));
    mvc.perform(
            post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"a@x.io\",\"password\":\"correct horse battery\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.tokenType").value("Bearer"))
        .andExpect(header().string("Cache-Control", containsString("no-store")));
  }

  @Test
  void writesToMarketDataStillNeedAToken() throws Exception {
    mvc.perform(post("/api/v1/market/probe")).andExpect(status().isUnauthorized());
  }

  @Test
  void authFailuresBecomeProblemDetails() throws Exception {
    given(authService.login(anyString(), anyString()))
        .willThrow(
            new AuthException(
                AuthException.Reason.LOGIN_LOCKED,
                "Too many failed logins.",
                Duration.ofMinutes(15)));
    mvc.perform(
            post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"a@x.io\",\"password\":\"whatever\"}"))
        .andExpect(status().isTooManyRequests())
        .andExpect(header().string("Retry-After", "901"))
        .andExpect(jsonPath("$.code").value("LOGIN_LOCKED"));

    mvc.perform(
            post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"\",\"password\":\"\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
  }

  @Test
  void securityHeadersArePresent() throws Exception {
    mvc.perform(get("/api/v1/market/probe"))
        .andExpect(header().string("X-Content-Type-Options", "nosniff"))
        .andExpect(header().string("X-Frame-Options", "DENY"))
        .andExpect(
            header().string("Content-Security-Policy", containsString("default-src 'none'")));
  }

  /** Signs a token the way the issuer would, with a chosen issuer and expiry. */
  private static String token(JwtEncoder encoder, String issuer, Instant expiresAt) {
    JwtClaimsSet claims =
        JwtClaimsSet.builder()
            .issuer(issuer)
            .subject(UUID.randomUUID().toString())
            .issuedAt(expiresAt.minusSeconds(900))
            .expiresAt(expiresAt)
            .claim("email", "a@x.io")
            .claim("roles", List.of("USER"))
            .build();
    return encoder
        .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
        .getTokenValue();
  }

  /** Stand-in endpoints for "some protected API" and "some market data API". */
  @RestController
  static class ProbeController {
    /** A protected endpoint. */
    @GetMapping("/api/v1/probe")
    String probe() {
      return "ok";
    }

    /** A public market data endpoint. */
    @GetMapping("/api/v1/market/probe")
    String market() {
      return "ok";
    }

    /** A write under the market path, which must not be public. */
    @org.springframework.web.bind.annotation.PostMapping("/api/v1/market/probe")
    String marketWrite() {
      return "ok";
    }
  }

  /** Beans the user module expects from the app module. */
  @TestConfiguration(proxyBeanMethods = false)
  @org.springframework.boot.context.properties.EnableConfigurationProperties(
      ai.tradepilot.user.auth.SecurityProperties.class)
  static class Probes {
    /** Test clock. */
    @Bean
    java.time.Clock clock() {
      return java.time.Clock.systemUTC();
    }
  }

  static {
    // Guard against an accidental short test key.
    if (Base64.getDecoder().decode(SECRET).length < 32) {
      throw new IllegalStateException("test secret too short");
    }
  }
}
