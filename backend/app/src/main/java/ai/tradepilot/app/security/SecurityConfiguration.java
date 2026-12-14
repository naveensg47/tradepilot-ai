package ai.tradepilot.app.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

/**
 * HTTP security for the whole application (ADR-0009). Lives in the app module because this is where
 * every module's endpoints come together, so all access rules are readable in one place.
 *
 * <p>Model: a stateless REST API protected by OAuth 2.0 bearer tokens (JWT, RFC 6750). Deny by
 * default: a path is public only if it is listed below.
 */
@Configuration(proxyBeanMethods = false)
@EnableWebSecurity
public class SecurityConfiguration {

  /** Endpoints a client calls to obtain or end a session, so they cannot require a token. */
  static final String[] AUTH_PUBLIC_PATHS = {
    "/api/v1/auth/signup",
    "/api/v1/auth/login",
    "/api/v1/auth/login/code",
    "/api/v1/auth/refresh",
    "/api/v1/auth/logout"
  };

  /**
   * The single filter chain.
   *
   * <ul>
   *   <li><b>Stateless</b>: no HTTP session; each request proves itself with its bearer token.
   *   <li><b>CSRF off</b>: CSRF abuses cookies the browser sends automatically. This API
   *       authenticates with an {@code Authorization} header, which a forged cross-site request
   *       cannot add, so CSRF tokens would add nothing. Revisit if a cookie is ever used.
   *   <li><b>Public</b>: health/info probes, the auth endpoints, and read-only market data (public
   *       exchange prices, no user data; the Phase 1 web UI reads them before any login exists).
   *   <li><b>Everything else</b>, including future order and account APIs and the other actuator
   *       endpoints, needs a valid token.
   *   <li><b>Headers</b>: Spring Security's defaults (nosniff, frame DENY, no-cache, HSTS on HTTPS)
   *       plus a Content-Security-Policy that forbids loading anything, since this server only
   *       returns JSON.
   * </ul>
   *
   * @param http Spring Security's builder
   * @param jwtAuthenticationConverter maps the token's roles claim to authorities
   * @return the configured chain
   * @throws Exception when the configuration is invalid
   */
  @Bean
  SecurityFilterChain apiSecurity(
      HttpSecurity http, JwtAuthenticationConverter jwtAuthenticationConverter) throws Exception {
    http.csrf(AbstractHttpConfigurer::disable)
        .httpBasic(AbstractHttpConfigurer::disable)
        .formLogin(AbstractHttpConfigurer::disable)
        .logout(AbstractHttpConfigurer::disable)
        .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .authorizeHttpRequests(auth ->
            auth.requestMatchers("/actuator/health", "/actuator/health/**", "/actuator/info")
                .permitAll()
                .requestMatchers(HttpMethod.POST, AUTH_PUBLIC_PATHS)
                .permitAll()
                .requestMatchers(HttpMethod.GET, "/api/v1/market/**")
                .permitAll()
                .requestMatchers("/error")
                .permitAll()
                .anyRequest()
                .authenticated())
        .oauth2ResourceServer(
            oauth -> oauth.jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter)))
        .headers(headers ->
            headers.contentSecurityPolicy(
                csp -> csp.policyDirectives("default-src 'none'; frame-ancestors 'none'")));
    return http.build();
  }
}
