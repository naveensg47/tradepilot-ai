package ai.tradepilot.analysis.judge.claude;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ai.tradepilot.analysis.TestCandles;
import ai.tradepilot.analysis.indicator.IndicatorCalculator;
import ai.tradepilot.analysis.indicator.IndicatorSeries;
import ai.tradepilot.analysis.indicator.IndicatorSettings;
import ai.tradepilot.analysis.judge.AiSpendHistory;
import ai.tradepilot.analysis.judge.JudgeResult;
import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.analysis.judge.SetupRequest;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.analysis.levels.LevelBehaviour;
import ai.tradepilot.analysis.levels.LevelCall;
import ai.tradepilot.analysis.regime.MarketRegime;
import ai.tradepilot.analysis.regime.RegimeAssessment;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.DerivativesStats;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Unit tests for the Claude adapter that need no network. */
class ClaudeSetupJudgeTest {

  private static final Clock CLOCK =
      Clock.fixed(Instant.parse("2026-12-07T10:00:00Z"), ZoneOffset.UTC);

  @Test
  void onlyTheFallbackInTheSameJudgmentReusesRenderedContext() {
    var renders = new java.util.concurrent.atomic.AtomicInteger();
    var builder =
        new SetupPromptBuilder() {
          @Override
          public String userMessage(SetupRequest request) {
            renders.incrementAndGet();
            return super.userMessage(request);
          }
        };
    var judge = new ClaudeSetupJudge(settings(""), builder, budget(settings("")), CLOCK);
    var first = judge.new InvocationPrompt(request().withMarketInputs("first context"));
    var second = judge.new InvocationPrompt(request().withMarketInputs("second context"));
    judge.judge(request());
    assertThat(renders.get()).isZero();
    var strong = first.params(true).rawParams().messages();
    var separate = second.params(false).rawParams().messages();
    assertThat(first.params(false).rawParams().messages()).isEqualTo(strong);
    assertThat(separate).isNotEqualTo(strong);
    assertThat(renders.get()).isEqualTo(2);
    judge.close();
  }

  @Test
  void failedRenderingLeavesFallbackFreeToRetry() {
    var builder =
        new SetupPromptBuilder() {
          boolean fail = true;

          @Override
          public String userMessage(SetupRequest request) {
            if (fail) {
              fail = false;
              throw new IllegalStateException("render failed");
            }
            return super.userMessage(request);
          }
        };
    var judge = new ClaudeSetupJudge(settings(""), builder, budget(settings("")), CLOCK);
    var prompt = judge.new InvocationPrompt(request());
    assertThatThrownBy(() -> prompt.params(true)).isInstanceOf(IllegalStateException.class);
    assertThat(prompt.params(false).rawParams().messages()).hasSize(1);
    judge.close();
  }

  @Test
  void withoutAKeyEverySetupIsSkippedAsDisabled() {
    var judge =
        new ClaudeSetupJudge(settings(""), new SetupPromptBuilder(), budget(settings("")), CLOCK);

    JudgeResult result = judge.judge(request());

    assertThat(result)
        .isInstanceOfSatisfying(
            JudgeResult.Unavailable.class, u -> assertThat(u.code()).isEqualTo("AI_DISABLED"));
  }

  @Test
  void requestCarriesSchemaFallbacksAndPrompt() {
    var judge =
        new ClaudeSetupJudge(
            settings("test-key"), new SetupPromptBuilder(), budget(settings("test-key")), CLOCK);

    var params = judge.new InvocationPrompt(request()).params(false);

    assertThat(params.rawParams().model().asString()).isEqualTo("claude-opus-5-5");
    assertThat(params.rawParams().outputConfig()).isPresent();
    assertThat(params.rawParams().fallbacks()).isPresent();
    judge.close();
  }

  @Test
  void keyMomentsGoToTheStrongerModelAtItsEffort() {
    StrongModelSettings strong =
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
    var judge =
        new ClaudeSetupJudge(
            settings("test-key"),
            strong,
            new SetupPromptBuilder(),
            budget(settings("test-key")),
            CLOCK);

    var params = judge.new InvocationPrompt(request()).params(true);

    assertThat(params.rawParams().model().asString()).isEqualTo("claude-fable-5-2");
    assertThat(params.rawParams().maxTokens()).isEqualTo(16000);
    assertThat(params.rawParams().fallbacks()).isPresent();
    assertThat(judge.new InvocationPrompt(request()).params(false).rawParams().model().asString())
        .isEqualTo("claude-opus-5-5");
    judge.close();
  }

  @Test
  void systemPromptIsCachedForAnHourOnBothModels() {
    var judge =
        new ClaudeSetupJudge(
            settings("test-key"),
            StrongModelSettings.off(),
            new PromptCacheSettings(true, true, new BigDecimal("0.05"), new BigDecimal("0.025")),
            new SetupPromptBuilder(),
            budget(settings("test-key")),
            CLOCK);

    var usual =
        judge.new InvocationPrompt(request())
            .params(false)
            .rawParams()
            .system()
            .orElseThrow()
            .asBetaTextBlockParams();
    var strong =
        judge.new InvocationPrompt(request())
            .params(true)
            .rawParams()
            .system()
            .orElseThrow()
            .asBetaTextBlockParams();

    assertThat(usual)
        .singleElement()
        .satisfies(b -> {
          assertThat(b.text()).isEqualTo(new SetupPromptBuilder().systemPrompt());
          assertThat(b.cacheControl().orElseThrow().ttl())
              .contains(com.anthropic.models.beta.messages.BetaCacheControlEphemeral.Ttl.TTL_1H);
        });
    assertThat(strong)
        .singleElement()
        .satisfies(b ->
            assertThat(b.cacheControl().orElseThrow().ttl())
                .contains(com.anthropic.models.beta.messages.BetaCacheControlEphemeral.Ttl.TTL_1H));
    judge.close();
  }

  @Test
  void cacheTokensArePricedAsInputEquivalents() {
    PromptCacheSettings hour =
        new PromptCacheSettings(true, true, new BigDecimal("0.05"), new BigDecimal("0.025"));
    PromptCacheSettings fiveMinutes =
        new PromptCacheSettings(true, false, new BigDecimal("0.1"), BigDecimal.ZERO);

    // 5,700 plain + 2,300 written at 2x + 0 read.
    assertThat(hour.inputEquivalent(5_700, 2_300, 0)).isEqualTo(10_300);
    // 5,700 plain + 2,300 read at 0.05x = 115.
    assertThat(hour.inputEquivalent(5_700, 0, 2_300)).isEqualTo(5_815);
    assertThat(fiveMinutes.inputEquivalent(0, 1_000, 1_000)).isEqualTo(1_350);
    // The stronger model reads its own cache at its own price share.
    assertThat(hour.forStrongModel().inputEquivalent(5_700, 0, 8_000)).isEqualTo(5_900);
    assertThat(fiveMinutes.forStrongModel().enabled()).as("0 turns it off").isFalse();
  }

  @Test
  void tradeVerdictMapsToTheDomain() {
    SetupJudgement judgement =
        ClaudeSetupJudge.toJudgement(
            new ClaudeVerdict(
                ClaudeVerdict.Decision.TRADE,
                ClaudeVerdict.Side.LONG,
                ClaudeVerdict.Kind.TREND_PULLBACK,
                4,
                "Close below EMA 50",
                "Pullback to EMA 20 in an uptrend.",
                List.of("ADX 31", "RSI 52"),
                "  Buying: the price dipped in a steady uptrend and buyers are back.  ",
                0,
                0,
                0,
                0,
                null,
                List.of(),
                List.of(),
                List.of()));

    assertThat(judgement.trade()).isTrue();
    assertThat(judgement.direction()).isEqualTo(Direction.LONG);
    assertThat(judgement.setupType()).isEqualTo(SetupType.TREND_PULLBACK);
    assertThat(judgement.conviction()).isEqualTo(4);
    assertThat(judgement.summary())
        .isEqualTo("Buying: the price dipped in a steady uptrend and buyers are back.");
    assertThat(judgement.plan()).as("no prices given, so no plan of its own").isNull();
  }

  @Test
  void tradeVerdictKeepsTheAisOwnPrices() {
    SetupJudgement judgement =
        ClaudeSetupJudge.toJudgement(
            new ClaudeVerdict(
                ClaudeVerdict.Decision.TRADE,
                ClaudeVerdict.Side.SHORT,
                ClaudeVerdict.Kind.LIQUIDITY_SWEEP,
                3,
                "Close back above 3782",
                "Swept yesterday's high and closed back below with a big red candle.",
                List.of("PDH 3782 swept", "Dollar firmer"),
                "Selling: price poked above yesterday's high and got pushed straight back.",
                3786,
                3768,
                3755,
                3734,
                ClaudeVerdict.TradeType.INTRADAY,
                List.of(
                    new ClaudeVerdict.Ready(
                        ClaudeVerdict.Side.LONG,
                        ClaudeVerdict.Kind.BREAK_RETEST,
                        4,
                        3753,
                        3747,
                        3762,
                        3770,
                        0,
                        45,
                        "Buy a retest of 3753 that holds.",
                        ClaudeVerdict.TradeType.SWING),
                    new ClaudeVerdict.Ready(
                        ClaudeVerdict.Side.SHORT,
                        ClaudeVerdict.Kind.BREAKOUT,
                        3,
                        3740,
                        3730,
                        3735,
                        0,
                        0,
                        30,
                        "Wrong side: the stop is below a short's entry.",
                        null)),
                List.of(),
                List.of()));

    assertThat(judgement.plan().stop()).isEqualTo(3786);
    assertThat(judgement.plan().target1()).isEqualTo(3768);
    assertThat(judgement.plan().target3()).isEqualTo(3734);
    assertThat(judgement.plan().style()).isEqualTo(TradingStyle.INTRADAY);
    assertThat(judgement.readyTrades())
        .as("the inconsistent ready trade is dropped")
        .singleElement()
        .satisfies(r -> {
          assertThat(r.trigger()).isEqualTo(3753);
          assertThat(r.validMinutes()).isEqualTo(45);
          assertThat(r.style()).isEqualTo(TradingStyle.SWING);
        });
  }

  @Test
  void readyTradesMayWaitLongerForBiggerTradeTypes() {
    assertThat(ClaudeSetupJudge.maxValidMinutes(null)).isEqualTo(120);
    assertThat(ClaudeSetupJudge.maxValidMinutes(TradingStyle.SCALP)).isEqualTo(120);
    assertThat(ClaudeSetupJudge.maxValidMinutes(TradingStyle.INTRADAY)).isEqualTo(240);
    assertThat(ClaudeSetupJudge.maxValidMinutes(TradingStyle.SWING)).isEqualTo(480);
  }

  @Test
  void levelCallsAreKeptWithoutATradeOnePerSide() {
    SetupJudgement judgement =
        ClaudeSetupJudge.toJudgement(
            new ClaudeVerdict(
                ClaudeVerdict.Decision.NO_TRADE,
                ClaudeVerdict.Side.NONE,
                ClaudeVerdict.Kind.NONE,
                1,
                "x",
                "Waiting for the level.",
                List.of(),
                "Staying out: price is between two levels.",
                0,
                0,
                0,
                0,
                null,
                List.of(),
                List.of(),
                List.of(
                    new ClaudeVerdict.Level(
                        3640, ClaudeVerdict.Expect.FAKE_BREAK, 3622, "Weak volume into the high."),
                    new ClaudeVerdict.Level(3655, ClaudeVerdict.Expect.TURN_BACK, 3640, "Second"),
                    new ClaudeVerdict.Level(3622, ClaudeVerdict.Expect.BREAK, 0, "No target"),
                    new ClaudeVerdict.Level(
                        3622, ClaudeVerdict.Expect.TURN_BACK, 3635, "Held twice."))));

    assertThat(judgement.levelCalls())
        .extracting(LevelCall::level, LevelCall::expect, LevelCall::points)
        .containsExactly(
            org.assertj.core.groups.Tuple.tuple(3640.0, LevelBehaviour.FAKE_BREAK, 18.0),
            org.assertj.core.groups.Tuple.tuple(3622.0, LevelBehaviour.TURN_BACK, 13.0));
  }

  @Test
  void noTradeVerdictDropsDirectionAndType() {
    SetupJudgement judgement =
        ClaudeSetupJudge.toJudgement(
            new ClaudeVerdict(
                ClaudeVerdict.Decision.NO_TRADE,
                ClaudeVerdict.Side.NONE,
                ClaudeVerdict.Kind.NONE,
                0,
                "A pullback to EMA 20",
                "Price is extended.",
                null,
                " ",
                0,
                0,
                0,
                0,
                null,
                List.of(),
                List.of(),
                List.of()));

    assertThat(judgement.trade()).isFalse();
    assertThat(judgement.direction()).isNull();
    assertThat(judgement.conviction()).isEqualTo(1);
    assertThat(judgement.keyFactors()).isEmpty();
    assertThat(judgement.summary()).as("blank summary is stored as missing").isNull();
  }

  @Test
  void inconsistentTradeVerdictIsRejected() {
    assertThatThrownBy(() ->
            ClaudeSetupJudge.toJudgement(
                new ClaudeVerdict(
                    ClaudeVerdict.Decision.TRADE,
                    ClaudeVerdict.Side.NONE,
                    ClaudeVerdict.Kind.BREAKOUT,
                    4,
                    "x",
                    "y",
                    List.of(),
                    "z",
                    0,
                    0,
                    0,
                    0,
                    null,
                    List.of(),
                    List.of(),
                    List.of())))
        .isInstanceOf(IllegalArgumentException.class);
  }

  /** Builds a realistic request from synthetic candles. */
  static SetupRequest request() {
    List<Candle> candles = TestCandles.fromPath(400, i -> 100 + i * 0.5, 0.1);
    IndicatorSeries series =
        new IndicatorCalculator(IndicatorSettings.defaults()).calculate(candles);
    return new SetupRequest(
        "BTCUSD",
        Timeframe.H1,
        candles.getLast().openTime(),
        new RegimeAssessment(MarketRegime.TRENDING_UP, "ADX 30 >= 25 and EMA 50 rising", 12),
        series.snapshotAt(series.lastIndex()),
        new DerivativesStats(
            "BTCUSD", new BigDecimal("0.01"), new BigDecimal("1000"), null, null, null, null),
        candles.subList(candles.size() - 5, candles.size()),
        null);
  }

  private static ClaudeSettings settings(String key) {
    return new ClaudeSettings(
        key,
        "claude-opus-5-5",
        "medium",
        8000,
        Duration.ofSeconds(30),
        300,
        new BigDecimal("5"),
        new BigDecimal("4"),
        new BigDecimal("20"),
        new BigDecimal("0.05"));
  }

  private static DailyAiBudget budget(ClaudeSettings settings) {
    return new DailyAiBudget(settings, since -> AiSpendHistory.AiUsage.NONE, CLOCK);
  }

  @Test
  void rejectedRequestsOnlyExposeFixedCategories() {
    assertThat(ClaudeSetupJudge.rejectDetail("Credit balance is too low. Sensitive detail"))
        .isEqualTo("Claude API error 400 (billing)");
    assertThat(ClaudeSetupJudge.rejectDetail("Invalid output_config.format private text"))
        .isEqualTo("Claude API error 400 (output schema)");
    assertThat(ClaudeSetupJudge.rejectDetail("prompt is too long: private"))
        .isEqualTo("Claude API error 400 (input length)");
    assertThat(ClaudeSetupJudge.rejectDetail("private text")).isEqualTo("Claude API error 400");
    assertThat(ClaudeSetupJudge.rejectDetail(null)).isEqualTo("Claude API error 400");
  }

  @Test
  void rejectsBlankRenderedContentBeforeDispatch() {
    var builder =
        new SetupPromptBuilder() {
          @Override
          public String userMessage(SetupRequest r) {
            return "  ";
          }
        };
    var judge = new ClaudeSetupJudge(settings(""), builder, budget(settings("")), CLOCK);
    assertThatThrownBy(() -> judge.new InvocationPrompt(request()).params(false))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void realSdkRejectsTwiceThenPausesWithoutAnotherReservation() throws Exception {
    var calls = new java.util.concurrent.atomic.AtomicInteger();
    var server =
        com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
    server.createContext(
        "/",
        x -> {
          calls.incrementAndGet();
          x.getRequestBody().readAllBytes();
          byte[] body =
              """
              {"type":"error","error":{"type":"invalid_request_error","message":"Your credit balance is too low. private data"}}
              """
                  .getBytes(java.nio.charset.StandardCharsets.UTF_8);
          x.getResponseHeaders().add("Content-Type", "application/json");
          x.sendResponseHeaders(400, body.length);
          try (var out = x.getResponseBody()) {
            out.write(body);
          }
        });
    server.start();
    var config = settings("fixture");
    var ledger = org.mockito.Mockito.spy(budget(config));
    var judge = new ClaudeSetupJudge(config, new SetupPromptBuilder(), ledger, CLOCK);
    try {
      judge.close();
      var local =
          com.anthropic.client.okhttp.AnthropicOkHttpClient.builder()
              .apiKey("fixture")
              .maxRetries(0)
              .baseUrl("http://127.0.0.1:" + server.getAddress().getPort())
              .build();
      org.springframework.test.util.ReflectionTestUtils.setField(judge, "client", local);
      for (int i = 0; i < 2; i++) {
        var rejected = (JudgeResult.Unavailable) judge.judge(request());
        assertThat(rejected.detail()).isEqualTo("Claude API error 400 (billing)");
      }
      var blocked = (JudgeResult.Unavailable) judge.judge(request());
      assertThat(blocked.code()).isEqualTo("AI_REQUEST_BLOCKED");
      assertThat(blocked.call()).isNull();
      assertThat(calls.get()).isEqualTo(2);
      org.mockito.Mockito.verify(ledger, org.mockito.Mockito.times(2)).tryReserve();
    } finally {
      server.stop(0);
      judge.close();
    }
  }
}
