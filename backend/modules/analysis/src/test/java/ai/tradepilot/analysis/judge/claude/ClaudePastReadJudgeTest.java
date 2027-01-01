package ai.tradepilot.analysis.judge.claude;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ai.tradepilot.analysis.pasttest.InstructionVersion;
import ai.tradepilot.analysis.pasttest.PastAnswer;
import ai.tradepilot.analysis.pasttest.PastQuestion;
import ai.tradepilot.analysis.pasttest.PastReadException;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.models.messages.batches.BatchCreateParams;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** The batch adapter against a local stand-in for the AI service: real SDK, no network, no key. */
class ClaudePastReadJudgeTest {

  private static final String TAG = SetupPromptBuilder.PROMPT_VERSION;

  private final AtomicReference<String> status = new AtomicReference<>("in_progress");
  private final AtomicReference<String> results = new AtomicReference<>("");
  private final AtomicReference<String> sent = new AtomicReference<>();
  private volatile int createStatus = 200;
  private HttpServer server;
  private ClaudePastReadJudge judge;

  @BeforeEach
  void start() throws IOException {
    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext("/", this::serve);
    server.start();
    judge =
        new ClaudePastReadJudge(
            settings(),
            new PromptCacheSettings(true, true, new BigDecimal("0.05"), BigDecimal.ZERO),
            new PastReadPrompts(new SetupPromptBuilder()));
    judge.close();
    ReflectionTestUtils.setField(
        judge,
        "client",
        AnthropicOkHttpClient.builder()
            .apiKey("fixture")
            .maxRetries(0)
            .baseUrl("http://127.0.0.1:" + server.getAddress().getPort())
            .build());
  }

  @AfterEach
  void stop() {
    judge.close();
    server.stop(0);
  }

  @Test
  void aPastDayOfAnIndexIsAskedInPlainTextWithItsOwnInstructions() {
    String tag = judge.indexDayVersion().tag();
    PastQuestion question = PastQuestion.ofText("d1", "Market: Nifty 50. Now: Mon 12:00");

    var request = judge.params(tag, List.of(question)).requests().getFirst();
    assertThat(request.params().system().orElseThrow().asTextBlockParams().getFirst().text())
        .contains("Indian stock index")
        .doesNotContain("Bitcoin");
    assertThat(request.params().messages().getFirst().content().asString())
        .startsWith("Market: Nifty 50. Now: Mon 12:00")
        .contains("They are");
    assertThat(judge.worstCost(tag, question)).isPositive();
    assertThat(judge.versions()).extracting(InstructionVersion::tag).doesNotContain(tag);
    assertThatThrownBy(() -> new PastQuestion("d1", null))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void theLiveInstructionsAreTestedWordForWord() {
    BatchCreateParams params =
        judge.params(TAG, List.of(new PastQuestion("q1", ClaudeSetupJudgeTest.request())));

    var request = params.requests().getFirst();
    var system = request.params().system().orElseThrow().asTextBlockParams().getFirst();
    assertThat(system.text()).isEqualTo(new SetupPromptBuilder().systemPrompt());
    assertThat(system.cacheControl()).isPresent();
    assertThat(request.params().model().asString()).isEqualTo("claude-opus-5-5");
    assertThat(request.params().outputConfig().orElseThrow().format()).isPresent();
    assertThat(request.params().messages().getFirst().content().asString())
        .startsWith(new SetupPromptBuilder().userMessage(ClaudeSetupJudgeTest.request()))
        .contains("They are missing, not quiet");
  }

  @Test
  void theVersionWithOtherMarketsDiffersOnlyInItsNote() {
    PastQuestion question = new PastQuestion("q1", ClaudeSetupJudgeTest.request());

    var params =
        judge
            .params(PastReadPrompts.WITH_MARKETS, List.of(question))
            .requests()
            .getFirst()
            .params();

    assertThat(params.system().orElseThrow().asTextBlockParams().getFirst().text())
        .isEqualTo(new SetupPromptBuilder().systemPrompt());
    assertThat(params.messages().getFirst().content().asString())
        .startsWith(new SetupPromptBuilder().userMessage(ClaudeSetupJudgeTest.request()))
        .contains("A market that is not listed was closed")
        .doesNotContain("Judge from the chart alone");
  }

  @Test
  void versionsDifferAndTheFirstIsTheLiveOne() {
    List<InstructionVersion> versions = judge.versions();

    assertThat(versions.getFirst().live()).isTrue();
    assertThat(versions).filteredOn(InstructionVersion::live).hasSize(1);
    assertThat(versions).extracting(InstructionVersion::tag).doesNotHaveDuplicates();
    assertThatThrownBy(() -> judge.worstCost("other", question("q1")))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void sendsAGroupAndReadsItsAnswersAtHalfPrice() {
    String id = judge.send(TAG, List.of(question("q1"), question("q2"), question("q3")));
    assertThat(id).isEqualTo("msgbatch_1");
    assertThat(sent.get()).contains("\"custom_id\":\"q2\"").contains("chanceHigherPct");

    assertThat(judge.collect(id)).isEmpty();

    status.set("ended");
    results.set(
        succeeded("q1", "end_turn", answer(64))
            + succeeded("q2", "max_tokens", "{")
            + "{\"custom_id\":\"q3\",\"result\":{\"type\":\"expired\"}}\n");
    Optional<List<PastAnswer>> answers = judge.collect(id);

    assertThat(answers).isPresent();
    PastAnswer good = answers.get().get(0);
    assertThat(good.usable()).isTrue();
    assertThat(good.chanceHigherPct()).isEqualTo(64);
    assertThat(good.judgement().trade()).isTrue();
    assertThat(good.judgement().plan().target1()).isEqualTo(310);
    // (1000 + 8000 x 0.05) x $4 + 1000 x $20 per million, halved.
    assertThat(good.costDollars()).isEqualByComparingTo("0.0128");
    PastAnswer cut = answers.get().get(1);
    assertThat(cut.usable()).isFalse();
    assertThat(cut.askAgain()).isFalse();
    assertThat(cut.costDollars()).isPositive();
    PastAnswer late = answers.get().get(2);
    assertThat(late.askAgain()).isTrue();
    assertThat(late.costDollars()).isZero();
  }

  @Test
  void anAnswerThatBreaksARuleIsNotScored() {
    status.set("ended");
    results.set(succeeded("q1", "end_turn", answer(140)));

    assertThat(judge.collect("msgbatch_1").orElseThrow().getFirst().usable()).isFalse();
  }

  @Test
  void theWorstCostCoversARealAnswerAtFullLength() {
    // 8,000 answer tokens at $20 per million, halved, is $0.08 before any input.
    assertThat(judge.worstCost(TAG, question("q1")))
        .isBetween(new BigDecimal("0.10"), new BigDecimal("0.25"));
  }

  @Test
  void aRefusedGroupWasNotSentAServerErrorMayHaveBeen() {
    createStatus = 400;
    assertThatThrownBy(() -> judge.send(TAG, List.of(question("q1"))))
        .isInstanceOfSatisfying(
            PastReadException.class,
            e -> {
              assertThat(e.maybeSent()).isFalse();
              assertThat(e.getMessage()).isEqualTo("Claude API error 400 (billing)");
            });
    createStatus = 500;
    assertThatThrownBy(() -> judge.send(TAG, List.of(question("q1"))))
        .isInstanceOfSatisfying(PastReadException.class, e -> assertThat(e.maybeSent()).isTrue());
  }

  private static PastQuestion question(String key) {
    return new PastQuestion(key, ClaudeSetupJudgeTest.request());
  }

  /** Plays the AI service. */
  private void serve(HttpExchange x) throws IOException {
    String body = new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
    String path = x.getRequestURI().getPath();
    if (path.endsWith("/results")) {
      reply(x, 200, "application/x-jsonl", results.get());
    } else if ("POST".equals(x.getRequestMethod()) && createStatus != 200) {
      reply(
          x,
          createStatus,
          "application/json",
          "{\"type\":\"error\",\"error\":{\"type\":\"x\",\"message\":\"credit balance\"}}");
    } else {
      if ("POST".equals(x.getRequestMethod())) {
        sent.set(body);
      }
      reply(x, 200, "application/json", batch());
    }
  }

  private static void reply(HttpExchange x, int code, String type, String text) throws IOException {
    byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
    x.getResponseHeaders().add("Content-Type", type);
    x.sendResponseHeaders(code, bytes.length);
    try (var out = x.getResponseBody()) {
      out.write(bytes);
    }
  }

  private String batch() {
    return """
    {"id":"msgbatch_1","type":"message_batch","processing_status":"%s",
     "request_counts":{"processing":0,"succeeded":1,"errored":0,"canceled":0,"expired":0},
     "created_at":"2026-12-26T00:00:00Z","expires_at":"2026-12-27T00:00:00Z",
     "ended_at":null,"archived_at":null,"cancel_initiated_at":null,
     "results_url":"http://127.0.0.1:%d/v1/messages/batches/msgbatch_1/results"}
    """
        .formatted(status.get(), server.getAddress().getPort());
  }

  private static String succeeded(String key, String stop, String text) {
    String escaped = text.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ");
    return ("{\"custom_id\":\"%s\",\"result\":{\"type\":\"succeeded\",\"message\":{\"id\":\"m\","
            + "\"type\":\"message\",\"role\":\"assistant\",\"model\":\"claude-opus-5-5\","
            + "\"content\":[{\"type\":\"text\",\"text\":\"%s\",\"citations\":null}],"
            + "\"stop_reason\":\"%s\",\"stop_sequence\":null,\"usage\":{\"input_tokens\":1000,"
            + "\"cache_creation_input_tokens\":0,\"cache_read_input_tokens\":8000,"
            + "\"output_tokens\":1000}}}}\n")
        .formatted(key, escaped, stop);
  }

  private static String answer(int chance) {
    return """
    {"read":{"decision":"TRADE","direction":"LONG","setupType":"BREAKOUT","conviction":4,
    "invalidation":"Back under 290","reasoning":"Clean break.","keyFactors":["trend"],
    "summary":"Buying the break.","stopPrice":290,"target1Price":310,"target2Price":320,
    "target3Price":330,"tradeType":"INTRADAY","readyTrades":[],"cancelReadyTrades":[],
    "levelCalls":[]},"chanceHigherPct":%d}
    """
        .formatted(chance);
  }

  private static ClaudeSettings settings() {
    return new ClaudeSettings(
        "fixture",
        "claude-opus-5-5",
        "medium",
        8000,
        Duration.ofSeconds(30),
        300,
        new BigDecimal("10"),
        new BigDecimal("4"),
        new BigDecimal("20"),
        new BigDecimal("0.05"));
  }
}
