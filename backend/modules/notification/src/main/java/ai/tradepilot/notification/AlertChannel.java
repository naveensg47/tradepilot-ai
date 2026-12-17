package ai.tradepilot.notification;

/**
 * Port: where alerts are delivered. Telegram implements it; tests use a fake. A second channel
 * (email, phone push) would be another implementation.
 */
public interface AlertChannel {

  /**
   * Whether the channel has what it needs to send (for Telegram: a bot token and a chat id).
   *
   * @return {@code true} when {@link #send(String)} can be tried
   */
  boolean configured();

  /**
   * Delivers one message.
   *
   * @param text plain text, at most {@link Alert#MAX_LENGTH} characters
   * @throws AlertDeliveryException when it was not delivered; the message never holds a secret
   */
  void send(String text);

  /**
   * The longest caption a picture may carry; {@link AlertService} sends a longer text as a separate
   * message after the picture (IR-06).
   *
   * @return the limit in UTF-16 code units; no limit by default
   */
  default int captionLimit() {
    return Integer.MAX_VALUE;
  }

  /**
   * Delivers a picture with a caption (ADR-0065). Channels that cannot send pictures send the text.
   * One call is one acknowledged part: it never sends a second message itself.
   *
   * @param png the picture
   * @param text the caption, at most {@link #captionLimit()} code units
   * @throws AlertDeliveryException when it was not delivered; the message never holds a secret
   */
  default void sendPhoto(byte[] png, String text) {
    send(text);
  }
}
