package ai.tradepilot.common.strategy;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.common.domain.TradingStyle;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** Unit tests for {@link StrategyNickname} (ADR-0139). */
class StrategyNicknameTest {

  /** Pinned: a change here means that every strategy the trader knows got another name. */
  @Test
  void namesNeverChange() {
    assertThat(StrategyNickname.of(TradingStyle.SCALP, "fab5eb8bf21e5786"))
        .isEqualTo("Maple Falcon");
    assertThat(StrategyNickname.of(TradingStyle.INTRADAY, "fdba7e417492998f"))
        .isEqualTo("Basalt Seal");
    assertThat(StrategyNickname.of(TradingStyle.SWING, "0206f753195027c4"))
        .isEqualTo("Canyon Bison");
  }

  @ParameterizedTest
  @EnumSource(TradingStyle.class)
  void everyNameOfATypeIsPossibleAndTwoWords(TradingStyle style) {
    Set<String> names = names(style, 200_000);

    assertThat(names).hasSize(160 * 48).allMatch(n -> n.matches("[A-Z][a-z]+ [A-Z][a-z]+"));
  }

  @Test
  void noAnimalServesTwoTradeTypes() {
    Set<String> seen = new HashSet<>();
    for (TradingStyle style : TradingStyle.values()) {
      Set<String> animals =
          names(style, 20_000).stream().map(n -> n.split(" ")[1]).collect(Collectors.toSet());
      assertThat(animals).hasSize(48);
      assertThat(seen).doesNotContainAnyElementsOf(animals);
      seen.addAll(animals);
    }
  }

  @Test
  void aStrategyWithoutAFingerprintHasNoName() {
    assertThat(StrategyNickname.of(TradingStyle.SWING, null)).isNull();
    assertThat(StrategyNickname.of(TradingStyle.SWING, " ")).isNull();
  }

  /** The names of many made-up fingerprints. */
  private static Set<String> names(TradingStyle style, int count) {
    return IntStream.range(0, count)
        .mapToObj(i -> StrategyNickname.of(style, Integer.toHexString(i * 7919)))
        .collect(Collectors.toSet());
  }
}
