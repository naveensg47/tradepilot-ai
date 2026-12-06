package ai.tradepilot.user.auth;

import ai.tradepilot.user.AppUser;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Component;

/**
 * Mints signed JWT access tokens. The token carries who the user is ({@code sub}) and their roles,
 * so every request is authorised without a database lookup.
 */
@Component
public class AccessTokenIssuer {

  /** Claim holding the user's roles; read back by the resource server's authority converter. */
  public static final String ROLES_CLAIM = "roles";

  private final JwtEncoder encoder;
  private final SecurityProperties.Jwt settings;
  private final Clock clock;

  /**
   * @param encoder signs tokens with the shared HMAC key
   * @param properties security settings (issuer and token lifetime)
   * @param clock time source
   */
  public AccessTokenIssuer(JwtEncoder encoder, SecurityProperties properties, Clock clock) {
    this.encoder = encoder;
    this.settings = properties.jwt();
    this.clock = clock;
  }

  /**
   * Issues an access token for a user.
   *
   * @param user the authenticated user
   * @return the compact JWT and its expiry
   */
  public IssuedToken issue(AppUser user) {
    Instant now = clock.instant();
    Instant expiresAt = now.plus(settings.accessTokenTtl());
    JwtClaimsSet claims =
        JwtClaimsSet.builder()
            .id(UUID.randomUUID().toString())
            .issuer(settings.issuer())
            .subject(user.id().toString())
            .issuedAt(now)
            .expiresAt(expiresAt)
            .claim("email", user.email())
            .claim(ROLES_CLAIM, List.of(user.role().name()))
            .build();
    JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
    String token = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    return new IssuedToken(token, expiresAt);
  }

  /**
   * A freshly issued token.
   *
   * @param value the token string sent to the client
   * @param expiresAt when it stops being accepted
   */
  public record IssuedToken(String value, Instant expiresAt) {}
}
