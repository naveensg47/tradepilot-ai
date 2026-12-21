package ai.tradepilot.signal.mylevels;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Tests the trader's chart levels in memory, their touches and their AI lines (ADR-0111). */
class UserLevelBookTest {

  private static final Instant NOW = Instant.parse("2026-12-21T09:00:00Z");
  private static final UUID USER = UUID.fromString("00000000-0000-0000-0000-000000000001");

  private final UserLevelBook book = new UserLevelBook();

  /** A level on gold. */
  private static UserLevel level(long id, String price, String note) {
    return new UserLevel(id, USER, "XAUTUSD", new BigDecimal(price), note, NOW, NOW, null);
  }

  @Test
  void aCrossFromEitherSideIsATouchButTheFirstPriceIsNot() {
    book.replace(List.of(level(1, "2650", null)));

    assertThat(book.onPrice("XAUTUSD", 2655, NOW)).isEmpty();
    List<UserLevelReachedEvent> down = book.onPrice("XAUTUSD", 2649.5, NOW);

    assertThat(down).singleElement().satisfies(e -> assertThat(e.fromBelow()).isFalse());
  }

  @Test
  void aLevelStaysQuietForHalfAnHourAfterATouch() {
    book.replace(List.of(level(1, "2650", null)));
    book.onPrice("XAUTUSD", 2648, NOW);
    assertThat(book.onPrice("XAUTUSD", 2650, NOW)).hasSize(1);

    book.onPrice("XAUTUSD", 2648, NOW.plusSeconds(60));
    assertThat(book.onPrice("XAUTUSD", 2651, NOW.plusSeconds(120))).isEmpty();

    // Half an hour later the next cross alerts again.
    assertThat(book.onPrice("XAUTUSD", 2648, NOW.plus(Duration.ofMinutes(31))))
        .singleElement()
        .satisfies(e -> assertThat(e.fromBelow()).isFalse());
  }

  @Test
  void otherInstrumentsAreNotTouched() {
    book.replace(List.of(level(1, "2650", null)));
    book.onPrice("BTCUSD", 2600, NOW);

    assertThat(book.onPrice("BTCUSD", 2700, NOW)).isEmpty();
  }

  @Test
  void theAiReadListsLevelsNearestFirstWithTheirDistance() {
    book.replace(List.of(level(1, "2700", null), level(2, "2650.5", "last week's \"high\"")));
    book.onPrice("XAUTUSD", 2640, NOW);

    List<String> lines = new UserLevelInput(book).lines("XAUTUSD", NOW);

    assertThat(lines)
        .containsExactly(
            "- Your level at 2650.5 (\"last week's 'high'\"): 10.5 above the price (drawn by the"
                + " trader)",
            "- Your level at 2700: 60 above the price (drawn by the trader)");
    assertThat(new UserLevelInput(book).lines("BTCUSD", NOW)).isEmpty();
  }

  @Test
  void labelsAreOneShortLine() {
    assertThat(UserLevelService.cleanNote("  old\nhigh ")).isEqualTo("old high");
    assertThat(UserLevelService.cleanNote("   ")).isNull();
    assertThatThrownBy(() -> UserLevelService.cleanNote("x".repeat(61)))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
