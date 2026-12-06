package ai.tradepilot.user.auth;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import javax.crypto.SecretKey;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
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
 * Beans for third-party security objects that need configuring before use (ADR-0013). Our own
 * classes ({@link AuthService}, {@link AccessTokenIssuer}, the repositories) are stereotype
 * components found by component scanning; only objects we cannot annotate are created here.
 *
 * <p>This module both issues tokens ({@link JwtEncoder}) and verifies them ({@link JwtDecoder}),
 * with one shared HMAC key. Spring Boot's resource-server support picks up the decoder and verifies
 * the {@code Authorization: Bearer} header on every request.
 */
@Configuration(proxyBeanMethods = false)
public class AuthConfiguration {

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
}
