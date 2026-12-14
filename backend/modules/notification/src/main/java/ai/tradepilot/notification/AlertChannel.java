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
}
