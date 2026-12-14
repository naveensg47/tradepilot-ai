package ai.tradepilot.user.web;

import ai.tradepilot.user.AppUser;
import ai.tradepilot.user.auth.AccessTokenIssuer;
import ai.tradepilot.user.auth.AuthService;
import ai.tradepilot.user.auth.AuthTokens;
import ai.tradepilot.user.auth.LoginResult;
import ai.tradepilot.user.web.AuthDtos.CodeRequiredResponse;
import ai.tradepilot.user.web.AuthDtos.LoginCodeRequest;
import ai.tradepilot.user.web.AuthDtos.LoginRequest;
import ai.tradepilot.user.web.AuthDtos.RefreshRequest;
import ai.tradepilot.user.web.AuthDtos.SignupRequest;
import ai.tradepilot.user.web.AuthDtos.TokenResponse;
import ai.tradepilot.user.web.AuthDtos.UserResponse;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Authentication endpoints (TDD section 9). Sign-up, login, refresh and logout are public (they are
 * how a client gets a token); {@code /me} needs a valid access token. Which paths are public is
 * decided centrally in the app module's {@code SecurityConfiguration}.
 */
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

  private final AuthService authService;

  /**
   * @param authService authentication use cases
   */
  public AuthController(AuthService authService) {
    this.authService = authService;
  }

  /**
   * Creates an account (only when {@code tradepilot.security.signup-enabled=true}).
   *
   * @param request email and password
   * @return the new account, without any secret
   */
  @PostMapping("/signup")
  @ResponseStatus(HttpStatus.CREATED)
  public UserResponse signup(@Valid @RequestBody SignupRequest request) {
    AppUser user = authService.signup(request.email(), request.password());
    return new UserResponse(user.id(), user.email(), List.of(user.role().name()));
  }

  /**
   * Logs in with email and password.
   *
   * @param request email and password
   * @return access and refresh tokens, or (with two-step sign-in on) a challenge to send back with
   *     an authenticator code; never cached by browsers or proxies
   */
  @PostMapping("/login")
  public ResponseEntity<?> login(@Valid @RequestBody LoginRequest request) {
    return switch (authService.login(request.email(), request.password())) {
      case LoginResult.SignedIn signedIn -> tokens(signedIn.tokens());
      case LoginResult.CodeNeeded needed ->
          ResponseEntity.ok()
              .cacheControl(CacheControl.noStore())
              .body(new CodeRequiredResponse(true, needed.challenge(), needed.expiresAt()));
    };
  }

  /**
   * Second step of a two-step sign-in: the challenge from {@link #login} plus a code.
   *
   * @param request challenge and code
   * @return access and refresh tokens
   */
  @PostMapping("/login/code")
  public ResponseEntity<TokenResponse> loginCode(@Valid @RequestBody LoginCodeRequest request) {
    return tokens(authService.completeLogin(request.challenge(), request.code()));
  }

  /**
   * Exchanges a refresh token for a new token pair. The old refresh token stops working.
   *
   * @param request the current refresh token
   * @return new access and refresh tokens
   */
  @PostMapping("/refresh")
  public ResponseEntity<TokenResponse> refresh(@Valid @RequestBody RefreshRequest request) {
    return tokens(authService.refresh(request.refreshToken()));
  }

  /**
   * Logs out: revokes the session the refresh token belongs to. Always succeeds.
   *
   * @param request the current refresh token
   */
  @PostMapping("/logout")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void logout(@Valid @RequestBody RefreshRequest request) {
    authService.logout(request.refreshToken());
  }

  /**
   * Returns who the caller is, read from the verified access token (no database call).
   *
   * @param jwt the verified access token
   * @return id, email and roles
   */
  @GetMapping("/me")
  public UserResponse me(@AuthenticationPrincipal Jwt jwt) {
    List<String> roles = jwt.getClaimAsStringList(AccessTokenIssuer.ROLES_CLAIM);
    return new UserResponse(
        UUID.fromString(jwt.getSubject()),
        jwt.getClaimAsString("email"),
        roles == null ? List.of() : roles);
  }

  /** Wraps tokens in a response that browsers and proxies must not store. */
  private static ResponseEntity<TokenResponse> tokens(AuthTokens tokens) {
    TokenResponse body =
        new TokenResponse(
            "Bearer",
            tokens.accessToken(),
            tokens.accessTokenExpiresAt(),
            tokens.refreshToken(),
            tokens.refreshTokenExpiresAt());
    return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
  }
}
