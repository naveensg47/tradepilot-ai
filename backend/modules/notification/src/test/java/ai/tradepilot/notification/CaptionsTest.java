package ai.tradepilot.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** Unit tests for {@link Captions}: Unicode-safe caption bounds (IR-06, Sprint 00 F04). */
class CaptionsTest {

  @Test
  void aTextThatFitsIsKeptWhole() {
    assertThat(Captions.caption("one\ntwo", 1024)).isEqualTo("one\ntwo");
  }

  @Test
  void aLongTextKeepsOnlyItsFirstLine() {
    assertThat(Captions.caption("first\n" + "x".repeat(2000), 1024)).isEqualTo("first");
  }

  /** Sprint 00 F04: a first line over the limit was sent whole and Telegram refused the photo. */
  @Test
  void aFirstLineOverTheLimitIsCutWithAnEllipsis() {
    String caption = Captions.caption("y".repeat(2000) + "\nrest", 1024);

    assertThat(caption).hasSize(1024).endsWith("…").startsWith("yyy");
  }

  @Test
  void aCutNeverSplitsASurrogatePair() {
    // Each 😀 is two UTF-16 code units; a cut at an odd position would split one.
    String text = "😀".repeat(20);

    for (int limit = 2; limit < 30; limit++) {
      String cut = Captions.bound(text, limit);
      assertThat(cut.length()).isLessThanOrEqualTo(limit);
      assertThat(cut).endsWith("…");
      String kept = cut.substring(0, cut.length() - 1);
      assertThat(kept.codePoints().allMatch(cp -> cp == 0x1F600)).as("limit %d", limit).isTrue();
    }
  }

  @Test
  void aCutNeverSplitsAnEmojiSequenceOrAnAccent() {
    String family = "👨‍👩‍👧";
    String accented = "é";
    String text = "ab" + family + accented + "z".repeat(50);

    String cut = Captions.bound(text, 2 + family.length());

    assertThat(cut).isEqualTo("ab…");
    assertThat(Captions.bound(text, 2 + family.length() + 2)).isEqualTo("ab" + family + "…");
  }

  @Test
  void prefixKeepsWholeCharactersOnly() {
    assertThat(Captions.prefix("a😀b", 2)).isEqualTo("a");
    assertThat(Captions.prefix("a😀b", 3)).isEqualTo("a😀");
    assertThat(Captions.prefix("abc", 10)).isEqualTo("abc");
  }

  @Test
  void aLimitBelowTwoIsRefused() {
    assertThatThrownBy(() -> Captions.bound("abc", 1)).isInstanceOf(IllegalArgumentException.class);
  }
}
