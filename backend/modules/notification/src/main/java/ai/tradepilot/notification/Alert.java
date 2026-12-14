package ai.tradepilot.notification;

import java.util.Objects;

/**
 * One message for the trader, ready to send.
 *
 * @param type the kind, which decides whether it is sent (the trader's switch)
 * @param text the message in plain words; sent as plain text, never parsed as markup
 */
public record Alert(AlertType type, String text) {

  /** Telegram refuses messages longer than 4096 characters; longer text is cut with a marker. */
  public static final int MAX_LENGTH = 4000;

  /** Added at the end of a message that was cut. */
  private static final String CUT = "\n… (full text in the app)";

  /** Requires both fields and keeps the text within Telegram's limit. */
  public Alert {
    Objects.requireNonNull(type, "type");
    Objects.requireNonNull(text, "text");
    if (text.length() > MAX_LENGTH) {
      text = text.substring(0, MAX_LENGTH - CUT.length()) + CUT;
    }
  }
}
