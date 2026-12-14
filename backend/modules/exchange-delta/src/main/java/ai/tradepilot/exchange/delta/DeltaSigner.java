package ai.tradepilot.exchange.delta;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.time.Clock;
import java.util.HexFormat;
import java.util.function.Supplier;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Signs private Delta Exchange requests.
 *
 * <p>Per Delta's docs the prehash is {@code method + timestamp + path + queryString + body}, where
 * {@code timestamp} is Unix seconds, {@code path} includes the {@code /v2} prefix, {@code
 * queryString} includes the leading {@code ?} (or is empty) and {@code body} is the exact JSON sent
 * (or empty). The signature is the hex HMAC-SHA256 of the prehash keyed with the API secret, and is
 * valid for 5 seconds.
 */
public class DeltaSigner {

  private static final String HMAC_ALGORITHM = "HmacSHA256";

  private final Supplier<DeltaCredentials> credentials;
  private final Clock clock;

  /**
   * @param credentials API key pair; must be configured before {@link #sign} is called
   * @param clock time source, injectable for tests
   */
  public DeltaSigner(DeltaCredentials credentials, Clock clock) {
    this(() -> credentials, clock);
  }

  /**
   * Signs with whatever key the supplier returns at the time of each request, so a key saved in
   * Settings takes effect at once (ADR-0057).
   *
   * @param credentials supplies the current key pair
   * @param clock time source, injectable for tests
   */
  public DeltaSigner(Supplier<DeltaCredentials> credentials, Clock clock) {
    this.credentials = credentials;
    this.clock = clock;
  }

  /** Returns {@code true} if credentials are available for signing. */
  public boolean canSign() {
    return credentials.get().isConfigured();
  }

  /**
   * Produces the authentication headers for one request.
   *
   * @param method HTTP method in upper case
   * @param path request path including {@code /v2}
   * @param queryString query string including the leading {@code ?}, or empty
   * @param body exact request body, or empty
   * @return header values to attach to the request
   * @throws IllegalStateException if credentials are not configured
   */
  public SignedHeaders sign(String method, String path, String queryString, String body) {
    DeltaCredentials key = credentials.get();
    if (!key.isConfigured()) {
      throw new IllegalStateException("Delta API credentials are not configured");
    }
    String timestamp = Long.toString(clock.instant().getEpochSecond());
    String prehash = method + timestamp + path + queryString + body;
    return new SignedHeaders(key.apiKey(), timestamp, hmacSha256Hex(key.apiSecret(), prehash));
  }

  /**
   * Computes a lowercase hex HMAC-SHA256.
   *
   * @param secret signing key
   * @param data message to sign
   * @return hex digest
   */
  static String hmacSha256Hex(String secret, String data) {
    try {
      Mac mac = Mac.getInstance(HMAC_ALGORITHM);
      mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM));
      return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
    } catch (GeneralSecurityException e) {
      // HmacSHA256 is mandatory on every JRE, so this indicates a broken runtime.
      throw new IllegalStateException("HMAC-SHA256 unavailable", e);
    }
  }

  /**
   * Authentication header values for a signed request.
   *
   * @param apiKey value of the {@code api-key} header
   * @param timestamp value of the {@code timestamp} header (Unix seconds)
   * @param signature value of the {@code signature} header (hex)
   */
  public record SignedHeaders(String apiKey, String timestamp, String signature) {

    /** Hides the signature so the record is safe to log. */
    @Override
    public String toString() {
      return "SignedHeaders[timestamp=" + timestamp + "]";
    }
  }
}
