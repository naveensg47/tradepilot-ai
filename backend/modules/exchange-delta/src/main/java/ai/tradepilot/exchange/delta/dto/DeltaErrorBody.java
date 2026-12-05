package ai.tradepilot.exchange.delta.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.Map;

/**
 * Delta error body. Delta uses two shapes, both handled here:
 *
 * <ul>
 *   <li>API errors: {@code {"success": false, "error": {"code": "insufficient_margin", ...}}}
 *   <li>Gateway errors: {@code {"error": "SignatureExpired", "message": "..."}}
 * </ul>
 *
 * @param error either an object with a {@code code} field or a plain string
 * @param message optional human-readable message (gateway shape)
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record DeltaErrorBody(Object error, String message) {

  /** Returns the error code from either shape, or {@code "unknown"}. */
  public String code() {
    if (error instanceof Map<?, ?> map && map.get("code") != null) {
      return String.valueOf(map.get("code"));
    }
    if (error instanceof String text && !text.isBlank()) {
      return text;
    }
    return "unknown";
  }
}
