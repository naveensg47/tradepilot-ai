package ai.tradepilot.user.web;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Request and response bodies of {@link AuthController}. Kept separate from the domain records so
 * the API contract can evolve without changing the model, and so the password hash can never leak
 * into a response by accident.
 */
final class AuthDtos {

  private AuthDtos() {}

  /**
   * Sign-up request. Password strength is checked again in the service (single source of truth).
   *
   * @param email login email
   * @param password plain-text password
   */
  record SignupRequest(
      @NotBlank @Email @Size(max = 254) String email,
      @NotBlank @Size(min = 12, max = 72) String password) {}

  /**
   * Login request.
   *
   * @param email login email
   * @param password plain-text password
   */
  record LoginRequest(
      @NotBlank @Size(max = 254) String email, @NotBlank @Size(max = 72) String password) {}

  /**
   * Refresh or logout request.
   *
   * @param refreshToken refresh token from the last login or refresh
   */
  record RefreshRequest(@NotBlank @Size(max = 128) String refreshToken) {}

  /**
   * Token pair returned by login and refresh.
   *
   * @param tokenType always {@code Bearer}
   * @param accessToken JWT for the {@code Authorization} header
   * @param accessTokenExpiresAt access token expiry
   * @param refreshToken single-use refresh token
   * @param refreshTokenExpiresAt refresh token expiry
   */
  record TokenResponse(
      String tokenType,
      String accessToken,
      Instant accessTokenExpiresAt,
      String refreshToken,
      Instant refreshTokenExpiresAt) {}

  /**
   * Public view of an account.
   *
   * @param id account id
   * @param email login email
   * @param roles granted roles
   */
  record UserResponse(UUID id, String email, List<String> roles) {}
}
