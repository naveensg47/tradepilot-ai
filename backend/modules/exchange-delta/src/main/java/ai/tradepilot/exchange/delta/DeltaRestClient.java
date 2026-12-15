package ai.tradepilot.exchange.delta;

import ai.tradepilot.common.exchange.ExchangeAuthException;
import ai.tradepilot.common.exchange.ExchangeException;
import ai.tradepilot.common.exchange.ExchangeRateLimitedException;
import ai.tradepilot.common.exchange.ExchangeRejectedException;
import ai.tradepilot.exchange.delta.dto.DeltaEnvelope;
import ai.tradepilot.exchange.delta.dto.DeltaErrorBody;
import io.github.resilience4j.ratelimiter.RateLimiter;
import io.github.resilience4j.ratelimiter.RequestNotPermitted;
import io.github.resilience4j.retry.Retry;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StreamUtils;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.json.JsonMapper;

/**
 * Low-level HTTP client for Delta Exchange REST API v2.
 *
 * <p>Responsibilities: build the exact query string and body, sign private requests, unwrap the
 * {@code {success, result}} envelope, translate failures into {@link ExchangeException} subtypes,
 * enforce a client-side rate limit and retry idempotent calls. Domain mapping lives in {@link
 * DeltaExchangeGateway}.
 *
 * <p>Retry policy: GET and DELETE are retried on retryable failures. POST (order placement) is
 * never retried here, because a timeout does not prove the order was rejected; the execution module
 * handles that through client order ids and reconciliation.
 */
@Component
public class DeltaRestClient {

  private static final Logger log = LoggerFactory.getLogger(DeltaRestClient.class);
  private static final String RATE_LIMIT_RESET_HEADER = "X-RATE-LIMIT-RESET";

  private final RestClient restClient;
  private final DeltaSigner signer;
  private final JsonMapper jsonMapper;
  private final RateLimiter rateLimiter;
  private final Retry retry;

  /**
   * Spring constructor: builds the HTTP client, signer, rate limiter and retry policy from the
   * adapter settings.
   *
   * @param properties adapter configuration
   * @param keys the key to sign with: saved in Settings, else from .env (ADR-0057)
   * @param jsonMapper application JSON mapper
   * @param clock application clock, used for request signatures
   */
  @Autowired
  public DeltaRestClient(
      DeltaProperties properties, DeltaKeys keys, JsonMapper jsonMapper, Clock clock) {
    this(
        DeltaHttpPolicies.restClient(properties),
        new DeltaSigner(keys::current, clock),
        jsonMapper,
        DeltaHttpPolicies.rateLimiter(properties),
        DeltaHttpPolicies.retry(properties));
    log.info(
        "Delta adapter configured: baseUrl={}, apiKey={} from {}",
        properties.baseUrl(),
        keys.current().maskedApiKey(),
        keys.source());
  }

  /** Returns whether a key is available now, so signed (trading) calls can work. */
  public boolean canSign() {
    return signer.canSign();
  }

  /**
   * Explicit constructor, used by tests to plug in their own collaborators.
   *
   * @param restClient HTTP client already configured with base URL, timeouts and User-Agent
   * @param signer request signer
   * @param jsonMapper JSON mapper for bodies and envelopes
   * @param rateLimiter client-side limiter shared by all calls
   * @param retry retry policy applied to idempotent calls
   */
  public DeltaRestClient(
      RestClient restClient,
      DeltaSigner signer,
      JsonMapper jsonMapper,
      RateLimiter rateLimiter,
      Retry retry) {
    this.restClient = restClient;
    this.signer = signer;
    this.jsonMapper = jsonMapper;
    this.rateLimiter = rateLimiter;
    this.retry = retry;
  }

  /**
   * Performs a GET request and returns the envelope's {@code result}.
   *
   * @param path path including {@code /v2}
   * @param query query parameters in the order they should appear; may be empty
   * @param signed whether to sign the request
   * @param resultType type of {@code result}
   * @param <T> result type
   * @return the deserialised result
   */
  public <T> T get(String path, Map<String, String> query, boolean signed, JavaType resultType) {
    String queryString = toQueryString(query);
    return withRetry(() -> execute(HttpMethod.GET, path, queryString, null, signed, resultType));
  }

  /**
   * Performs a signed POST. Not retried (see class documentation).
   *
   * @param path path including {@code /v2}
   * @param body request body, serialised to JSON
   * @param resultType type of {@code result}
   * @param <T> result type
   * @return the deserialised result
   */
  public <T> T post(String path, Object body, JavaType resultType) {
    String json = jsonMapper.writeValueAsString(body);
    return withRateLimit(() -> execute(HttpMethod.POST, path, "", json, true, resultType));
  }

  /**
   * Performs a signed DELETE with a JSON body. Retried, because cancelling is idempotent.
   *
   * @param path path including {@code /v2}
   * @param body request body, serialised to JSON
   * @param resultType type of {@code result}
   * @param <T> result type
   * @return the deserialised result
   */
  public <T> T delete(String path, Object body, JavaType resultType) {
    String json = jsonMapper.writeValueAsString(body);
    return withRetry(() -> execute(HttpMethod.DELETE, path, "", json, true, resultType));
  }

  /**
   * Performs a signed PUT with a JSON body. Retried, because setting a value twice gives the same
   * result.
   *
   * @param path path including {@code /v2}
   * @param body request body, serialised to JSON
   * @param resultType type of {@code result}
   * @param <T> result type
   * @return the deserialised result
   */
  public <T> T put(String path, Object body, JavaType resultType) {
    String json = jsonMapper.writeValueAsString(body);
    return withRetry(() -> execute(HttpMethod.PUT, path, "", json, true, resultType));
  }

  /** Returns a result type for a single object of {@code type}. */
  public JavaType typeOf(Class<?> type) {
    return jsonMapper.getTypeFactory().constructType(type);
  }

  /** Returns a {@code List<type>} result type. */
  public JavaType listOf(Class<?> type) {
    return jsonMapper.getTypeFactory().constructCollectionType(List.class, type);
  }

  /** Applies retry around the rate-limited call. */
  private <T> T withRetry(Supplier<T> call) {
    return Retry.decorateSupplier(retry, () -> withRateLimit(call)).get();
  }

  /** Applies the client-side rate limit; translates a refused permit into a throttling error. */
  private <T> T withRateLimit(Supplier<T> call) {
    try {
      return RateLimiter.decorateSupplier(rateLimiter, call).get();
    } catch (RequestNotPermitted e) {
      log.warn("Client-side rate limit reached for Delta API; request not sent");
      throw new ExchangeRateLimitedException("Client-side rate limit reached", Duration.ZERO);
    }
  }

  /**
   * Sends one request and handles the response. Package-private for tests.
   *
   * @return the envelope result
   */
  <T> T execute(
      HttpMethod method,
      String path,
      String queryString,
      String body,
      boolean signed,
      JavaType resultType) {
    long startNanos = System.nanoTime();
    try {
      RawResponse response =
          restClient
              .method(method)
              .uri(path + queryString)
              .headers(headers -> {
                headers.setAccept(List.of(MediaType.APPLICATION_JSON));
                if (body != null) {
                  headers.setContentType(MediaType.APPLICATION_JSON);
                }
                if (signed) {
                  DeltaSigner.SignedHeaders auth =
                      signer.sign(method.name(), path, queryString, body == null ? "" : body);
                  headers.set("api-key", auth.apiKey());
                  headers.set("timestamp", auth.timestamp());
                  headers.set("signature", auth.signature());
                }
              })
              .body(body == null ? "" : body)
              .exchange((request, res) ->
                  new RawResponse(
                      res.getStatusCode().value(),
                      res.getHeaders().getFirst(RATE_LIMIT_RESET_HEADER),
                      StreamUtils.copyToString(res.getBody(), StandardCharsets.UTF_8)));
      long tookMs = (System.nanoTime() - startNanos) / 1_000_000;
      log.debug("Delta {} {} -> {} in {} ms", method, path, response.status(), tookMs);
      return handle(method, path, response, resultType);
    } catch (ResourceAccessException e) {
      log.warn("Delta {} {} failed with I/O error: {}", method, path, e.getMessage());
      throw new ExchangeException("I/O error calling Delta " + path, "io_error", true, e);
    }
  }

  /** Maps a raw HTTP response to a result or an {@link ExchangeException}. */
  private <T> T handle(HttpMethod method, String path, RawResponse response, JavaType resultType) {
    int status = response.status();
    if (status >= 200 && status < 300) {
      return unwrap(path, response.body(), resultType);
    }
    String code = parseErrorCode(response.body());
    String message = "Delta %s %s failed: HTTP %d (%s)".formatted(method, path, status, code);
    if (status == 429) {
      Duration wait = parseResetMillis(response.rateLimitReset());
      log.warn("{}; exchange asks to wait {} ms", message, wait.toMillis());
      throw new ExchangeRateLimitedException(message, wait);
    }
    if (status == 401 || status == 403) {
      log.error("{} - check API key, signature, clock skew and IP whitelist", message);
      throw new ExchangeAuthException(message, code);
    }
    if (status >= 500) {
      log.warn(message);
      throw new ExchangeException(message, code, true, null);
    }
    log.warn(message);
    throw new ExchangeRejectedException(message, code);
  }

  /** Deserialises the success envelope and returns its result. */
  private <T> T unwrap(String path, String body, JavaType resultType) {
    try {
      JavaType envelopeType =
          jsonMapper.getTypeFactory().constructParametricType(DeltaEnvelope.class, resultType);
      DeltaEnvelope<T> envelope = jsonMapper.readValue(body, envelopeType);
      if (!envelope.success()) {
        String code = parseErrorCode(body);
        log.warn("Delta {} returned success=false ({})", path, code);
        throw new ExchangeRejectedException("Delta " + path + " returned success=false", code);
      }
      return envelope.result();
    } catch (JacksonException e) {
      log.error("Unparseable Delta response from {}: {}", path, e.getOriginalMessage());
      throw new ExchangeException("Unparseable response from " + path, "bad_response", false, e);
    }
  }

  /** Extracts an error code from either Delta error shape; never throws. */
  private String parseErrorCode(String body) {
    if (body == null || body.isBlank()) {
      return "empty_body";
    }
    try {
      return jsonMapper.readValue(body, DeltaErrorBody.class).code();
    } catch (JacksonException e) {
      return "non_json_body";
    }
  }

  /** Parses the {@code X-RATE-LIMIT-RESET} header (milliseconds); zero when absent or invalid. */
  static Duration parseResetMillis(String header) {
    if (header == null || header.isBlank()) {
      return Duration.ZERO;
    }
    try {
      return Duration.ofMillis(Math.max(0, Long.parseLong(header.trim())));
    } catch (NumberFormatException e) {
      return Duration.ZERO;
    }
  }

  /**
   * Builds {@code ?k=v&k2=v2} with URL-encoded values, preserving map order. The same string is
   * signed and sent, so ordering must be deterministic. A colon is left as it is: it is legal in a
   * query, and the HTTP client encodes the URI once more, which would turn {@code %3A} into {@code
   * %253A} (Delta then rejects {@code FUNDING:XAUTUSD}, ADR-0067).
   *
   * @param query parameters, may be empty
   * @return the query string with leading {@code ?}, or empty
   */
  static String toQueryString(Map<String, String> query) {
    if (query == null || query.isEmpty()) {
      return "";
    }
    StringJoiner joiner = new StringJoiner("&", "?", "");
    query.forEach((key, value) ->
        joiner.add(
            URLEncoder.encode(key, StandardCharsets.UTF_8)
                + "="
                + URLEncoder.encode(value, StandardCharsets.UTF_8).replace("%3A", ":")));
    return joiner.toString();
  }

  /** Status, rate-limit header and body captured from one HTTP exchange. */
  private record RawResponse(int status, String rateLimitReset, String body) {}
}
