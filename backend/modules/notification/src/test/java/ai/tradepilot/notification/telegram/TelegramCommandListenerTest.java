package ai.tradepilot.notification.telegram;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import ai.tradepilot.notification.AlertSettings;
import ai.tradepilot.notification.TestSettings;
import ai.tradepilot.notification.command.BotReplies;
import ai.tradepilot.notification.command.CommandHandler;
import ai.tradepilot.notification.command.CommandSettings;
import ai.tradepilot.notification.command.Incoming;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/** Unit tests for {@link TelegramCommandListener} against a local fake of the Bot API. */
class TelegramCommandListenerTest {

  private static final String UPDATES =
      """
      {"ok":true,"result":[
        {"update_id":10,"message":{"message_id":5,"date":1797242400,
          "chat":{"id":42,"type":"private"},"from":{"id":42},"text":"/status"}},
        {"update_id":11,"callback_query":{"id":"cb1","from":{"id":42},"data":"panic:abc",
          "message":{"message_id":6,"chat":{"id":42,"type":"private"}}}},
        {"update_id":12,"message":{"message_id":7,"date":1797242400,
          "chat":{"id":42,"type":"private"},"from":{"id":42},"sticker":{}}}
      ]}\
      """;

  private HttpServer server;
  private final Map<String, String> bodies = new ConcurrentHashMap<>();
  private final CommandHandler handler = mock(CommandHandler.class);
  private TelegramCommandListener listener;

  @BeforeEach
  void startFakeTelegram() throws IOException {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/",
        exchange -> {
          String path = exchange.getRequestURI().getPath();
          String method = path.substring(path.lastIndexOf('/') + 1);
          bodies.put(
              method,
              URLDecoder.decode(
                  new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8),
                  StandardCharsets.UTF_8));
          byte[] out =
              ("getUpdates".equals(method) ? UPDATES : "{\"ok\":true,\"result\":true}")
                  .getBytes(StandardCharsets.UTF_8);
          exchange.sendResponseHeaders(200, out.length);
          exchange.getResponseBody().write(out);
          exchange.close();
        });
    server.start();
    AlertSettings.Telegram bot =
        new AlertSettings.Telegram(
            "123:SECRET",
            "42",
            "http://127.0.0.1:" + server.getAddress().getPort(),
            Duration.ofSeconds(2));
    JsonMapper json = JsonMapper.builder().build();
    listener =
        new TelegramCommandListener(
            new TelegramBotApi(
                bot, HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY).build(), json),
            TestSettings.settings(),
            new CommandSettings(
                true, Duration.ofSeconds(1), Duration.ofSeconds(60), Duration.ofMinutes(2)),
            handler,
            json);
  }

  @AfterEach
  void stop() {
    server.stop(0);
  }

  @Test
  void readsCommandsAndButtonPressesAndMovesTheOffsetPastThem() {
    listener.pollOnce();

    verify(handler)
        .handle(
            eq(
                new Incoming.Command(
                    42, "private", 42, "/status", Instant.ofEpochSecond(1797242400))),
            any());
    verify(handler)
        .handle(eq(new Incoming.ButtonPress("cb1", 42, "private", 42, 6, "panic:abc")), any());
    assertThat(bodies.get("getUpdates")).contains("offset=0", "callback_query");

    listener.pollOnce();

    assertThat(bodies.get("getUpdates")).contains("offset=13");
  }

  @Test
  void buttonsGoAsAnInlineKeyboardToTheTradersChat() {
    listener.sendWithButtons(
        "Close everything?",
        List.of(
            new BotReplies.Button("Yes", "panic:abc"), new BotReplies.Button("No", "keep:abc")));

    assertThat(bodies.get("sendMessage"))
        .contains(
            "chat_id=42",
            "text=Close everything?",
            "\"inline_keyboard\":[[{\"text\":\"Yes\",\"callback_data\":\"panic:abc\"}],"
                + "[{\"text\":\"No\",\"callback_data\":\"keep:abc\"}]]");
  }

  @Test
  void replacingAMessageRemovesItsButtons() {
    listener.replace(6, "Kept trading.");

    assertThat(bodies.get("editMessageText"))
        .contains("chat_id=42", "message_id=6", "text=Kept trading.")
        .doesNotContain("reply_markup");
  }
}
