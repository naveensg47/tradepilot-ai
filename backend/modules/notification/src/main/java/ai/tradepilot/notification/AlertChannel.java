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
   * Delivers a picture with a caption (ADR-0065). Channels that cannot send pictures send the text.
   *
   * @param png the picture
   * @param text the caption, at most {@link Alert#MAX_LENGTH} characters
   * @throws AlertDeliveryException when it was not delivered; the message never holds a secret
   */
  default void sendPhoto(byte[] png, String text) {
    send(text);
  }
}
