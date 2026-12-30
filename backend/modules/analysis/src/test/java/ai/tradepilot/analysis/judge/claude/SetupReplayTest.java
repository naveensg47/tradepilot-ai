package ai.tradepilot.analysis.judge.claude;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.judge.AiSpendHistory;
import ai.tradepilot.analysis.judge.JudgeResult;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.ObjectMappers;
import com.sun.net.httpserver.HttpServer;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class SetupReplayTest {
  private static ClaudeSetupJudge fixture(StrongModelSettings strong) {
    var settings =
        new ClaudeSettings(
            "fixture-secret",
            "claude-opus-5-5",
            "medium",
            8000,
            Duration.ofSeconds(30),
            300,
            new BigDecimal("5"),
            new BigDecimal("4"),
            new BigDecimal("20"),
            new BigDecimal("0.05"));
    Clock clock = Clock.systemUTC();
    return new ClaudeSetupJudge(
        settings,
        strong,
        new SetupPromptBuilder(),
        new DailyAiBudget(settings, since -> AiSpendHistory.AiUsage.NONE, clock),
        clock);
  }

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
  void compareWithActualSdkOutputOnLoopback(boolean success) throws Exception {
    String verdict =
        """
        {"decision":"NO_TRADE","direction":"NONE","setupType":"NONE","conviction":1,
        "invalidation":"New high","reasoning":"The range held.","summary":"Waiting for a break.",
        "keyFactors":["Flat","Quiet"],"stopPrice":0,"target1Price":0,"target2Price":0,"target3Price":0,
        "tradeType":"SCALP","readyTrades":[],"cancelReadyTrades":[],"levelCalls":[]}
        """;
    String response =
        """
        {"id":"fixture","type":"message","role":"assistant","model":"answered-model",
        "content":[{"type":"text","text":%s}],"stop_reason":"end_turn","stop_sequence":null,
        "usage":{"input_tokens":5,"output_tokens":7}}
        """
            .formatted(ObjectMappers.jsonMapper().writeValueAsString(verdict));
    var observed = new ConcurrentHashMap<String, String>();
    var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/",
        exchange -> {
          observed.put("uri", exchange.getRequestURI().toString());
          observed.put("version", exchange.getRequestHeaders().getFirst("anthropic-version"));
          observed.put(
              "beta", String.join(",", exchange.getRequestHeaders().get("anthropic-beta")));
          observed.put(
              "body", new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
          byte[] error =
              "{\"type\":\"error\",\"error\":{\"type\":\"invalid_request_error\",\"message\":\"fixture-error\"}}"
                  .getBytes(StandardCharsets.UTF_8);
          exchange.getResponseHeaders().add("Content-Type", "application/json");
          if (success) error = response.getBytes(StandardCharsets.UTF_8);
          exchange.sendResponseHeaders(success ? 200 : 400, error.length);
          try (var out = exchange.getResponseBody()) {
            out.write(error);
          }
        });
    server.start();
    var judge = fixture(StrongModelSettings.off());
    try {
      judge.close();
      var client =
          AnthropicOkHttpClient.builder()
              .apiKey("fixture-secret")
              .baseUrl("http://127.0.0.1:" + server.getAddress().getPort())
              .maxRetries(0)
              .build();
      ReflectionTestUtils.setField(judge, "client", client);
      var r = ClaudeSetupJudgeTest.request();
      String brief =
          "- lessons you wrote in your review of 2026-09-16 (all instruments):\n  - synthetic £ 漢字";
      var request =
          new ai.tradepilot.analysis.judge.SetupRequest(
              r.symbol(),
              r.timeframe(),
              r.candleOpenTime(),
              r.regime(),
              r.indicators(),
              r.derivatives(),
              r.recentCandles(),
              r.news(),
              r.candidate(),
              r.priceAction(),
              brief,
              r.marketInputs());
      var result = judge.judge(request);
      if (success) assertThat(result).isInstanceOf(JudgeResult.Judged.class);
      else assertThat(result).isInstanceOf(JudgeResult.Unavailable.class);
      var replay = result.replay();
      assertThat(replay.envelope()).doesNotContain("fixture-secret", "fixture-error");
      var mapper = ObjectMappers.jsonMapper();
      var root = mapper.readTree(replay.envelope());
      var attempt = root.path("attempts").get(0);
      assertThat(root.path("judged").asBoolean()).isEqualTo(success);
      if (success) {
        assertThat(attempt.path("responseModel").asText()).isEqualTo("answered-model");
      }
      assertThat(root.path("endpoint").asText()).isEqualTo(observed.get("uri"));
      assertThat(root.path("anthropicVersion").asText()).isEqualTo(observed.get("version"));
      assertThat(attempt.path("beta").asText()).isEqualTo(observed.get("beta"));
      assertThat(attempt.path("body").asText()).isEqualTo(observed.get("body"));
      assertThat(mapper.writeValueAsString(result)).doesNotContain("replay", "messages");
      assertThat(result.toString()).doesNotContain("messages");
    } finally {
      server.stop(0);
      judge.close();
    }
  }

  @Test
  void fallbackRetainsBothRequestsAndPreservesResult() throws Exception {
    var strong =
        new StrongModelSettings(
            true,
            "claude-fable-5-2",
            "high",
            16000,
            Duration.ofSeconds(180),
            new BigDecimal("8"),
            new BigDecimal("40"),
            new BigDecimal("0.15"),
            new BigDecimal("0.4"),
            Duration.ofMinutes(30),
            1.5);
    var judge = fixture(strong);
    try {
      var prompt = judge.new InvocationPrompt(ClaudeSetupJudgeTest.request());
      prompt.params(true);
      prompt.params(false);
      var original =
          new JudgeResult.Judged(
              null, new ai.tradepilot.analysis.judge.AiCallInfo("answer", 1, 2, 3));
      var captured = (JudgeResult.Judged) prompt.attach(original);
      assertThat(captured.call()).isSameAs(original.call());
      var mapper = ObjectMappers.jsonMapper();
      var attempts = mapper.readTree(captured.replay().envelope()).path("attempts");
      assertThat(attempts.size()).isEqualTo(2);
      assertThat(attempts.get(0).path("lane").asText()).isEqualTo("strong");
      assertThat(attempts.get(1).path("lane").asText()).isEqualTo("standard");
      var first = mapper.readTree(attempts.get(0).path("body").asText());
      var second = mapper.readTree(attempts.get(1).path("body").asText());
      assertThat(first.path("messages")).isEqualTo(second.path("messages"));
      assertThat(first.at("/output_config/effort").asText()).isEqualTo("high");
      assertThat(second.at("/output_config/effort").asText()).isEqualTo("medium");
      assertThat(first.path("max_tokens").asInt()).isEqualTo(16000);
      assertThat(second.path("max_tokens").asInt()).isEqualTo(8000);
      assertThat(first.at("/output_config/format/schema").isObject()).isTrue();
      assertThat(judge.new InvocationPrompt(ClaudeSetupJudgeTest.request()).attach(original))
          .isSameAs(original);
    } finally {
      judge.close();
    }
  }
}
