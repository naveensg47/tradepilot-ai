package ai.tradepilot.api.autopilot;

import java.security.Principal;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Resolves the signed-in account from the request principal (the JWT subject is the user id). */
final class Accounts {

  private Accounts() {}

  /**
   * Returns the signed-in user's id.
   *
   * @param principal the authenticated principal
   * @return user id
   * @throws ResponseStatusException 401 when there is no valid principal
   */
  static UUID of(Principal principal) {
    try {
      return UUID.fromString(principal.getName());
    } catch (RuntimeException e) {
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign in again");
    }
  }
}
