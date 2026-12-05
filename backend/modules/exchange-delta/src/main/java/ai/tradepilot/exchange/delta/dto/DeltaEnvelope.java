package ai.tradepilot.exchange.delta.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Standard Delta success envelope: {@code {"success": true, "result": ...}}.
 *
 * @param success {@code true} for successful calls
 * @param result payload
 * @param <T> payload type
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record DeltaEnvelope<T>(boolean success, T result) {}
