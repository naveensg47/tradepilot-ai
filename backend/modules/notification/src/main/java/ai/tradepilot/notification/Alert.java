package ai.tradepilot.notification;

import java.util.Objects;

/**
 * One message for the trader, ready to send.
 *
 * @param type the kind, which decides whether it is sent (the trader's switch)
 * @param text the message in plain words; sent as plain text, never parsed as markup
 * @param chart a PNG picture of the trade sent with the text (ADR-0065), or {@code null} for text
 *     only; passed along as is, never compared
 */
public record Alert(AlertType type, String text, byte[] chart) {

  /** Telegram refuses messages longer than 4096 characters; longer text is cut with a marker. */
  public static final int MAX_LENGTH = 4000;

  /** Added at the end of a message that was cut. */
  private static final String CUT = "\n… (full text in the app)";

  /**
   * Requires both fields and keeps the text within Telegram's limit, cutting on a character
   * boundary so an emoji is never split (IR-06).
   */
  public Alert {
    Objects.requireNonNull(type, "type");
    Objects.requireNonNull(text, "text");
    if (text.length() > MAX_LENGTH) {
      text = Captions.prefix(text, MAX_LENGTH - CUT.length()) + CUT;
    }
  }

  /**
   * A text-only alert.
   *
   * @param type the kind
   * @param text the message in plain words
   */
  public Alert(AlertType type, String text) {
    this(type, text, null);
  }

  /**
   * Returns the same alert with a chart picture.
   *
   * @param png the picture
   * @return the alert with the picture
   */
  public Alert withChart(byte[] png) {
    return new Alert(type, text, png);
  }

  /**
   * @return {@code true} when a chart picture goes with the text
   */
  public boolean hasChart() {
    return chart != null && chart.length > 0;
  }
}
