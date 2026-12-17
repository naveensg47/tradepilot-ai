package ai.tradepilot.notification;

import java.text.BreakIterator;
import java.util.Locale;

/**
 * Cuts text to a channel's caption limit without breaking a character (IR-06): the cut falls on a
 * user-visible character boundary, so an emoji, a surrogate pair or a letter with its accent is
 * never split, and the result ends with an ellipsis when anything was cut.
 *
 * <p>Lengths are counted in UTF-16 code units ({@link String#length()}), which is never fewer than
 * the characters Telegram counts, so a bounded caption always fits.
 */
public final class Captions {

  /** Added where text was cut. */
  static final String ELLIPSIS = "…";

  private Captions() {}

  /**
   * The caption for a picture whose full text may be too long: the whole text when it fits, else
   * its first line, cut to the limit when even that is too long.
   *
   * @param text the full alert text
   * @param limit the most UTF-16 code units the caption may have, at least 2
   * @return a caption of at most {@code limit} code units
   */
  public static String caption(String text, int limit) {
    if (text.length() <= limit) {
      return text;
    }
    return bound(text.lines().findFirst().orElse(""), limit);
  }

  /**
   * Cuts one text to the limit on a character boundary, adding an ellipsis when it cut.
   *
   * @param text the text
   * @param limit the most UTF-16 code units the result may have, at least 2
   * @return the text, or its start plus an ellipsis
   */
  public static String bound(String text, int limit) {
    if (limit < 2) {
      throw new IllegalArgumentException("limit must be at least 2");
    }
    if (text.length() <= limit) {
      return text;
    }
    return prefix(text, limit - ELLIPSIS.length()) + ELLIPSIS;
  }

  /**
   * The longest start of a text that fits in {@code room} code units and ends on a user-visible
   * character boundary, so no surrogate pair, emoji sequence or accent is split.
   *
   * @param text the text
   * @param room the most UTF-16 code units, zero or more
   * @return the text when it fits, else its longest whole-character start
   */
  public static String prefix(String text, int room) {
    if (text.length() <= room) {
      return text;
    }
    BreakIterator chars = BreakIterator.getCharacterInstance(Locale.ROOT);
    chars.setText(text);
    int cut = chars.isBoundary(room) ? room : chars.preceding(room);
    return text.substring(0, cut == BreakIterator.DONE ? 0 : cut);
  }
}
