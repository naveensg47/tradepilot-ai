package ai.tradepilot.user.web;

import ai.tradepilot.user.auth.AuthException;
import java.util.stream.Collectors;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Turns authentication failures into RFC 7807 problem details (TDD section 9). Scoped to {@link
 * AuthController} and {@link TwoFactorController} so it cannot change how other modules' errors
 * look. Highest precedence so it wins over Spring Boot's generic problem-details handler
 * (spring.mvc.problemdetails.enabled) for validation errors, keeping the {@code code} property
 * clients rely on.
 */
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(assignableTypes = {AuthController.class, TwoFactorController.class})
public class AuthExceptionHandler {

  /**
   * Maps an {@link AuthException} to its HTTP status.
   *
   * @param e the failure
   * @return problem detail, with {@code Retry-After} when the login is locked
   */
  @ExceptionHandler(AuthException.class)
  public ResponseEntity<ProblemDetail> handleAuth(AuthException e) {
    HttpStatus status =
        switch (e.reason()) {
          case INVALID_CREDENTIALS, INVALID_REFRESH_TOKEN, INVALID_CHALLENGE ->
              HttpStatus.UNAUTHORIZED;
          case INVALID_CODE, WRONG_PASSWORD -> HttpStatus.BAD_REQUEST;
          case TWO_FACTOR_STATE, TWO_FACTOR_UNAVAILABLE -> HttpStatus.CONFLICT;
          case LOGIN_LOCKED -> HttpStatus.TOO_MANY_REQUESTS;
          case SIGNUP_DISABLED -> HttpStatus.FORBIDDEN;
          case EMAIL_TAKEN -> HttpStatus.CONFLICT;
          case WEAK_PASSWORD -> HttpStatus.BAD_REQUEST;
        };
    ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, e.getMessage());
    problem.setProperty("code", e.reason().name());
    ResponseEntity.BodyBuilder response = ResponseEntity.status(status);
    if (e.retryAfter() != null) {
      response.header(HttpHeaders.RETRY_AFTER, String.valueOf(e.retryAfter().toSeconds() + 1));
    }
    return response.body(problem);
  }

  /**
   * Reports which request fields failed validation. Values are not echoed back, since one of them
   * may be a password.
   *
   * @param e the validation failure
   * @return 400 problem detail listing the invalid fields
   */
  @ExceptionHandler(MethodArgumentNotValidException.class)
  public ProblemDetail handleInvalid(MethodArgumentNotValidException e) {
    String fields =
        e.getBindingResult().getFieldErrors().stream()
            .map(error -> error.getField() + " " + error.getDefaultMessage())
            .sorted()
            .collect(Collectors.joining("; "));
    ProblemDetail problem =
        ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Invalid request: " + fields);
    problem.setProperty("code", "VALIDATION_FAILED");
    return problem;
  }
}
