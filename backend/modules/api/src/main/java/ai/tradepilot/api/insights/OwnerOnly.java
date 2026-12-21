package ai.tradepilot.api.insights;

import ai.tradepilot.common.exchange.ExchangeOwner;
import java.security.Principal;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * Keeps the trader's private inputs and the review built from them to the exchange owner's account
 * (ADR-0071): thumbs and notes on AI reads steer the AI that trades the owner's key, and the
 * morning report is written from them.
 */
public final class OwnerOnly {

  private OwnerOnly() {}

  /**
   * Lets the request through only for the exchange owner.
   *
   * @param owner the configured exchange owner
   * @param principal the signed-in account (the JWT subject is the user id)
   * @throws ResponseStatusException 401 without a valid principal, 403 for any other account
   */
  public static void require(ExchangeOwner owner, Principal principal) {
    UUID user;
    try {
      user = UUID.fromString(principal.getName());
    } catch (RuntimeException e) {
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign in again");
    }
    if (!owner.is(user)) {
      throw new ResponseStatusException(
          HttpStatus.FORBIDDEN, "Only the exchange owner's account can use this");
    }
  }
}
