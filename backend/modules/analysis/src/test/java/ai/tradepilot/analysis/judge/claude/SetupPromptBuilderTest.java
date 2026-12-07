package ai.tradepilot.analysis.judge.claude;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** Unit tests for the prompt text. */
class SetupPromptBuilderTest {

  private final SetupPromptBuilder builder = new SetupPromptBuilder();

  @Test
  void systemPromptKeepsPricesAndSizeWithCode() {
    assertThat(builder.systemPrompt())
        .contains("Never")
        .contains("give prices, sizes or leverage")
        .contains("NO_TRADE is the normal, correct answer");
  }

  @Test
  void userMessageCarriesRegimeIndicatorsContextAndCandles() {
    String message = builder.userMessage(ClaudeSetupJudgeTest.request());

    assertThat(message)
        .contains("BTCUSD perpetual, 1h candles")
        .contains("Regime (from code): TRENDING_UP for 12 candle(s)")
        .contains("RSI14")
        .contains("funding rate 0.01% per funding interval")
        .contains("change over 6h $n/a")
        .contains("Recent candles");
    assertThat(message.lines().filter(l -> l.startsWith("2026-")).count()).isEqualTo(5);
  }

  @Test
  void userMessageIsDeterministic() {
    var request = ClaudeSetupJudgeTest.request();
    assertThat(builder.userMessage(request)).isEqualTo(builder.userMessage(request));
  }
}
