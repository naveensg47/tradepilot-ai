package ai.tradepilot.user.web;

import ai.tradepilot.user.auth.TwoFactorService;
import ai.tradepilot.user.web.AuthDtos.CodeRequest;
import ai.tradepilot.user.web.AuthDtos.DisableTwoFactorRequest;
import ai.tradepilot.user.web.AuthDtos.RecoveryCodesResponse;
import jakarta.validation.Valid;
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
 * Settings › Security: switching two-step sign-in with an authenticator app on and off (ADR-0054).
 * Every endpoint needs a signed-in user and acts only on that user's own account.
 */
@RestController
@RequestMapping("/api/v1/auth/two-factor")
public class TwoFactorController {

  private final TwoFactorService twoFactor;

  /**
   * @param twoFactor two-step sign-in use cases
   */
  public TwoFactorController(TwoFactorService twoFactor) {
    this.twoFactor = twoFactor;
  }

  /**
   * Returns whether it is available, on, and how many recovery codes are left.
   *
   * @param jwt the verified access token
   * @return the current state
   */
  @GetMapping
  public TwoFactorService.Status status(@AuthenticationPrincipal Jwt jwt) {
    return twoFactor.status(userId(jwt));
  }

  /**
   * Starts setup: returns a new secret and the link for the QR code. Nothing changes at sign-in
   * until {@link #enable} confirms a code.
   *
   * @param jwt the verified access token
   * @return the secret and QR code link; never cached, since the secret is sensitive
   */
  @PostMapping("/setup")
  public ResponseEntity<TwoFactorService.Setup> setup(@AuthenticationPrincipal Jwt jwt) {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(twoFactor.beginSetup(userId(jwt), jwt.getClaimAsString("email")));
  }

  /**
   * Confirms the first code from the app and switches it on.
   *
   * @param jwt the verified access token
   * @param request the code
   * @return recovery codes, shown once; never cached
   */
  @PostMapping("/enable")
  public ResponseEntity<RecoveryCodesResponse> enable(
      @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CodeRequest request) {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(new RecoveryCodesResponse(twoFactor.enable(userId(jwt), request.code())));
  }

  /**
   * Switches it off; needs the password and a current or recovery code.
   *
   * @param jwt the verified access token
   * @param request password and code
   */
  @PostMapping("/disable")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void disable(
      @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody DisableTwoFactorRequest request) {
    twoFactor.disable(userId(jwt), request.password(), request.code());
  }

  /** Reads the account id from the token subject. */
  private static UUID userId(Jwt jwt) {
    return UUID.fromString(jwt.getSubject());
  }
}
