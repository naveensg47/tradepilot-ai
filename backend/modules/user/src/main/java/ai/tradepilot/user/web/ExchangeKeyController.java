package ai.tradepilot.user.web;

import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.user.keys.ExchangeKeyException;
import ai.tradepilot.user.keys.ExchangeKeyService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Settings › Exchange: the Delta API key, saved encrypted (ADR-0057). Responses never contain the
 * key or secret, only the last four characters of the key.
 *
 * <p>Each call takes {@code ?venue=TESTNET} (default) or {@code ?venue=LIVE}: the testnet and the
 * real Delta account each have their own key (ADR-0109).
 */
@RestController
@RequestMapping("/api/v1/settings/exchange-key")
public class ExchangeKeyController {

  private static final Logger log = LoggerFactory.getLogger(ExchangeKeyController.class);

  private final ExchangeKeyService keys;

  /**
   * @param keys exchange key use cases
   */
  public ExchangeKeyController(ExchangeKeyService keys) {
    this.keys = keys;
  }

  /**
   * Request body for saving a key.
   *
   * @param apiKey API key from Delta
   * @param apiSecret API secret from Delta, shown by Delta only once
   */
  public record SaveKeyRequest(
      @NotBlank @Size(max = 200) String apiKey, @NotBlank @Size(max = 200) String apiSecret) {

    /** Never prints the values. */
    @Override
    public String toString() {
      return "SaveKeyRequest[apiKey=****, apiSecret=****]";
    }
  }

  /**
   * What is saved and where the key in use comes from.
   *
   * @param jwt the verified access token
   * @param venue the testnet or the real account
   * @return the state
   */
  @GetMapping
  public ExchangeKeyService.Status status(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(defaultValue = "TESTNET") ExchangeVenue venue) {
    return keys.status(userId(jwt), venue);
  }

  /**
   * Saves the key and checks it with Delta.
   *
   * @param jwt the verified access token
   * @param venue the testnet or the real account
   * @param request key and secret
   * @return the new state and Delta's answer; never cached
   */
  @PutMapping
  public ResponseEntity<ExchangeKeyService.SaveResult> save(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(defaultValue = "TESTNET") ExchangeVenue venue,
      @Valid @RequestBody SaveKeyRequest request) {
    return ResponseEntity.ok()
        .cacheControl(CacheControl.noStore())
        .body(keys.save(userId(jwt), venue, request.apiKey(), request.apiSecret()));
  }

  /**
   * Removes the saved key; signing falls back to {@code .env}.
   *
   * @param jwt the verified access token
   * @param venue the testnet or the real account
   * @return the new state
   */
  @DeleteMapping
  public ExchangeKeyService.Status remove(
      @AuthenticationPrincipal Jwt jwt,
      @RequestParam(defaultValue = "TESTNET") ExchangeVenue venue) {
    return keys.remove(userId(jwt), venue);
  }

  /**
   * Maps a refused or invalid key to a problem detail. Uses 400 (not 401) for a refused key, since
   * a 401 would sign the trader out of the app.
   *
   * @param e the failure
   * @return problem detail with a {@code code} property
   */
  @ExceptionHandler(ExchangeKeyException.class)
  public ResponseEntity<ProblemDetail> handle(ExchangeKeyException e) {
    HttpStatus status =
        switch (e.reason()) {
          case UNAVAILABLE -> HttpStatus.CONFLICT;
          case INVALID, REFUSED -> HttpStatus.BAD_REQUEST;
        };
    log.debug("Exchange key request failed: {}", e.reason());
    ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, e.getMessage());
    problem.setProperty("code", e.reason().name());
    return ResponseEntity.status(status).body(problem);
  }

  /** Reads the account id from the token subject. */
  private static UUID userId(Jwt jwt) {
    return UUID.fromString(jwt.getSubject());
  }
}
