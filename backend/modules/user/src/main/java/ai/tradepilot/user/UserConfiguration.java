package ai.tradepilot.user;

import ai.tradepilot.user.auth.AccessTokenIssuer;
import ai.tradepilot.user.auth.AuthService;
import ai.tradepilot.user.auth.JdbcRefreshTokenRepository;
import ai.tradepilot.user.auth.JwtKeys;
import ai.tradepilot.user.auth.LoginAttemptLimiter;
import ai.tradepilot.user.auth.RefreshTokenRepository;
import ai.tradepilot.user.auth.SecurityProperties;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import java.time.Clock;
import javax.crypto.SecretKey;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;

/**
 * Wires the user module. Plain classes stay framework-free; Spring only sees them here.
 *
 * <p>This module both issues tokens ({@link JwtEncoder}) and verifies them ({@link JwtDecoder}),
 * with one shared HMAC key. Spring Boot's resource-server support picks up the decoder and verifies
 * the {@code Authorization: Bearer} header on every request.
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(SecurityProperties.class)
public class UserConfiguration {

  /** HMAC key for signing and verifying access tokens; fails startup when misconfigured. */
  @Bean
  SecretKey jwtSigningKey(SecurityProperties properties) {
    return JwtKeys.resolve(properties.jwt());
  }

  /**
   * Password hashing. The delegating encoder stores the algorithm in the hash ({@code
   * {bcrypt}...}), so the algorithm can be upgraded later without breaking existing passwords.
   */
  @Bean
  PasswordEncoder passwordEncoder() {
    return PasswordEncoderFactories.createDelegatingPasswordEncoder();
  }

  /** Signs access tokens with HS256. */
  @Bean
  JwtEncoder jwtEncoder(SecretKey jwtSigningKey) {
    return new NimbusJwtEncoder(new ImmutableSecret<>(jwtSigningKey));
  }

  /**
   * Verifies access tokens: signature (HS256 only, so an attacker cannot switch the algorithm),
   * expiry, not-before and issuer.
   */
  @Bean
  JwtDecoder jwtDecoder(SecretKey jwtSigningKey, SecurityProperties properties) {
    NimbusJwtDecoder decoder =
        NimbusJwtDecoder.withSecretKey(jwtSigningKey).macAlgorithm(MacAlgorithm.HS256).build();
    decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(properties.jwt().issuer()));
    return decoder;
  }

  /** Maps the {@code roles} claim to Spring Security authorities {@code ROLE_USER/ROLE_ADMIN}. */
  @Bean
  JwtAuthenticationConverter jwtAuthenticationConverter() {
    JwtGrantedAuthoritiesConverter authorities = new JwtGrantedAuthoritiesConverter();
    authorities.setAuthoritiesClaimName(AccessTokenIssuer.ROLES_CLAIM);
    authorities.setAuthorityPrefix("ROLE_");
    JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
    converter.setJwtGrantedAuthoritiesConverter(authorities);
    return converter;
  }

  /** Account storage on table {@code app_user}. */
  @Bean
  UserRepository userRepository(JdbcClient jdbcClient) {
    return new JdbcUserRepository(jdbcClient);
  }

  /** Refresh token storage on table {@code refresh_token}. */
  @Bean
  RefreshTokenRepository refreshTokenRepository(JdbcClient jdbcClient) {
    return new JdbcRefreshTokenRepository(jdbcClient);
  }

  /** Mints access tokens. */
  @Bean
  AccessTokenIssuer accessTokenIssuer(
      JwtEncoder jwtEncoder, SecurityProperties properties, Clock clock) {
    return new AccessTokenIssuer(jwtEncoder, properties.jwt(), clock);
  }

  /** Login brute-force protection. */
  @Bean
  LoginAttemptLimiter loginAttemptLimiter(SecurityProperties properties, Clock clock) {
    return new LoginAttemptLimiter(properties.login(), clock);
  }

  /** Sign-up, login, refresh and logout use cases. */
  @Bean
  AuthService authService(
      UserRepository users,
      RefreshTokenRepository refreshTokens,
      PasswordEncoder passwordEncoder,
      AccessTokenIssuer accessTokenIssuer,
      LoginAttemptLimiter loginAttemptLimiter,
      SecurityProperties properties,
      Clock clock) {
    return new AuthService(
        users,
        refreshTokens,
        passwordEncoder,
        accessTokenIssuer,
        loginAttemptLimiter,
        properties,
        clock);
  }
}
