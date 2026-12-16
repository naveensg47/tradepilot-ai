package ai.tradepilot.notification.telegram;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ai.tradepilot.notification.AlertDeliveryException;
import ai.tradepilot.notification.AlertSettings;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** Unit tests for {@link TelegramChannel} against a local fake of the Bot API. */
class TelegramChannelTest {

  private static final String TOKEN = "123456:SECRET-token";

  private HttpServer server;
  private final AtomicReference<String> path = new AtomicReference<>();
  private final AtomicReference<String> body = new AtomicReference<>();
  private final AtomicReference<String> raw = new AtomicReference<>();
  private final AtomicReference<String> contentType = new AtomicReference<>();
  private final AtomicInteger status = new AtomicInteger(200);
  private final AtomicReference<String> answer = new AtomicReference<>("{\"ok\":true}");

  @BeforeEach
  void startFakeTelegram() throws IOException {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/",
        exchange -> {
          path.set(exchange.getRequestURI().getPath());
          byte[] in = exchange.getRequestBody().readAllBytes();
          raw.set(new String(in, StandardCharsets.ISO_8859_1));
          contentType.set(exchange.getRequestHeaders().getFirst("Content-Type"));
          try {
            body.set(
                URLDecoder.decode(new String(in, StandardCharsets.UTF_8), StandardCharsets.UTF_8));
          } catch (IllegalArgumentException notAForm) {
            body.set("");
          }
          byte[] out = answer.get().getBytes(StandardCharsets.UTF_8);
          exchange.sendResponseHeaders(status.get(), out.length);
          exchange.getResponseBody().write(out);
          exchange.close();
        });
    server.start();
  }

  @AfterEach
  void stop() {
    server.stop(0);
  }

  @Test
  void postsPlainTextToTheChat() {
    channel(TOKEN, "42").send("🟢 Trade opened & more");

    assertThat(path.get()).isEqualTo("/bot" + TOKEN + "/sendMessage");
    assertThat(body.get())
        .contains("chat_id=42", "text=🟢 Trade opened & more", "disable_web_page_preview=true")
        .doesNotContain("parse_mode");
  }

  @Test
  void uploadsTheChartAsAPhotoWithTheTextAsCaption() {
    byte[] png = {(byte) 0x89, 'P', 'N', 'G', '%', 'z'};

    channel(TOKEN, "42").sendPhoto(png, "🟢 Trade opened");

    assertThat(path.get()).isEqualTo("/bot" + TOKEN + "/sendPhoto");
    assertThat(contentType.get()).startsWith("multipart/form-data; boundary=");
    assertThat(new String(raw.get().getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8))
        .contains("name=\"chat_id\"", "42", "name=\"caption\"", "🟢 Trade opened")
        .contains("name=\"photo\"; filename=\"trade.png\"", "Content-Type: image/png");
    assertThat(raw.get()).contains("PNG%z");
  }

  /**
   * IR-07: one photo call is one acknowledged part. The full text of a long alert is sent by
   * AlertService as its own part, so the channel never sends a second message itself.
   */
  @Test
  void aCaptionOverTelegramsLimitSendsOnlyThePhotoWithTheFirstLine() {
    String longText = "First line\n" + "x".repeat(1100);

    channel(TOKEN, "42").sendPhoto(new byte[] {1, 2, 3}, longText);

    assertThat(path.get()).isEqualTo("/bot" + TOKEN + "/sendPhoto");
    assertThat(raw.get()).contains("First line").doesNotContain("xxxxxxxxxx");
  }

  @Test
  void reportsItsCaptionLimit() {
    assertThat(channel(TOKEN, "42").captionLimit()).isEqualTo(1024);
  }

  @Test
  void reportsTelegramsReasonWithoutTheToken() {
    status.set(400);
    answer.set("{\"ok\":false,\"error_code\":400,\"description\":\"Bad Request: chat not found\"}");

    assertThatThrownBy(() -> channel(TOKEN, "42").send("hi"))
        .isInstanceOf(AlertDeliveryException.class)
        .hasMessageContaining("chat not found")
        .hasMessageNotContaining("SECRET")
        .satisfies(e -> assertThat(((AlertDeliveryException) e).retryable()).isFalse());
  }

  @Test
  void rateLimitsAndServerErrorsAreRetryable() {
    status.set(429);
    answer.set("{\"ok\":false,\"description\":\"Too Many Requests: retry after 3\"}");

    assertThatThrownBy(() -> channel(TOKEN, "42").send("hi"))
        .satisfies(e -> assertThat(((AlertDeliveryException) e).retryable()).isTrue());
  }

  @Test
  void unreachableTelegramNeverLeaksTheUrl() {
    server.stop(0);

    assertThatThrownBy(() -> channel(TOKEN, "42").send("hi"))
        .isInstanceOf(AlertDeliveryException.class)
        .hasMessageStartingWith("Telegram unreachable")
        .hasMessageNotContaining("SECRET");
  }

  @Test
  void notConfiguredWithoutTokenOrChat() {
    assertThat(channel("", "42").configured()).isFalse();
    assertThat(channel(TOKEN, " ").configured()).isFalse();
    assertThat(new AlertSettings.Telegram(TOKEN, "42", "x", Duration.ofSeconds(1)).toString())
        .doesNotContain("SECRET");
  }

  private TelegramChannel channel(String token, String chat) {
    AlertSettings.Telegram settings =
        new AlertSettings.Telegram(
            token,
            chat,
            "http://127.0.0.1:" + server.getAddress().getPort(),
            Duration.ofSeconds(2));
    return new TelegramChannel(
        settings,
        HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).build(),
        JsonMapper.builder().build());
  }
}
