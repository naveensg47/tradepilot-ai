package ai.tradepilot.context.http;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Plain HTTP GET for the public news, sentiment and calendar feeds (ADR-0028), on the JDK's own
 * client so the context module needs no web framework. Every call has a timeout and a clear user
 * agent; a non-2xx answer is an error, never an empty result.
 */
@Component
public class ContextHttp {

  /** Sent with every request so publishers can see who is calling. */
  static final String USER_AGENT = "TradePilotAI/0.1 (personal trading assistant)";

  private static final Duration TIMEOUT = Duration.ofSeconds(10);

  private final HttpClient client;

  /** Creates the client: follows normal redirects, 10 s connect timeout. */
  public ContextHttp() {
    this(
        HttpClient.newBuilder()
            .connectTimeout(TIMEOUT)
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build());
  }

  /**
   * @param client the client to use (tests)
   */
  ContextHttp(HttpClient client) {
    this.client = client;
  }

  /**
   * Fetches a URL.
   *
   * @param url absolute http(s) URL
   * @param headers extra request headers, for example an API key
   * @return the response body
   * @throws FeedException on a network error, a timeout or a non-2xx status
   */
  public byte[] get(String url, Map<String, String> headers) {
    HttpRequest.Builder request =
        HttpRequest.newBuilder(URI.create(url))
            .timeout(TIMEOUT)
            .header("User-Agent", USER_AGENT)
            .GET();
    headers.forEach(request::header);
    return send(url, request);
  }

  /**
   * Fetches a URL under another client name. {@link #get} adds a name given in its headers next to
   * the app's own, and a feed that sees both may refuse the call; here only the given one is sent.
   *
   * @param url absolute http(s) URL
   * @param agent the only User-Agent sent
   * @return the response body
   * @throws FeedException on a network error, a timeout or a non-2xx status
   */
  public byte[] getAs(String url, String agent) {
    return send(
        url,
        HttpRequest.newBuilder(URI.create(url)).timeout(TIMEOUT).header("User-Agent", agent).GET());
  }

  /** Sends a request and returns the body of a 2xx answer. */
  private byte[] send(String url, HttpRequest.Builder request) {
    try {
      HttpResponse<byte[]> response =
          client.send(request.build(), HttpResponse.BodyHandlers.ofByteArray());
      if (response.statusCode() / 100 != 2) {
        throw new FeedException("HTTP " + response.statusCode() + " from " + host(url));
      }
      return response.body();
    } catch (IOException e) {
      throw new FeedException(host(url) + " unreachable: " + e.getMessage(), e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new FeedException("Interrupted while calling " + host(url), e);
    }
  }

  /** The host of a URL, for messages that must not leak query strings or keys. */
  private static String host(String url) {
    String host = URI.create(url).getHost();
    return host == null ? "feed" : host;
  }
}
