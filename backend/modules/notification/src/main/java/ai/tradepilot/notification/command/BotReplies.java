package ai.tradepilot.notification.command;

import java.util.List;

/**
 * Port: how the command handler answers in the trader's chat. The Telegram listener implements it;
 * tests use a fake that records the answers. Every method writes to the one trader chat from {@code
 * .env}, never to a chat taken from an incoming message.
 */
public interface BotReplies {

  /**
   * A button under a message.
   *
   * @param label what the trader sees
   * @param data what comes back when it is pressed (at most 64 bytes in Telegram)
   */
  record Button(String label, String data) {}

  /**
   * Sends a plain-text message.
   *
   * @param text the message
   */
  void send(String text);

  /**
   * Sends a plain-text message with one button per row.
   *
   * @param text the message
   * @param buttons the buttons, top to bottom
   */
  void sendWithButtons(String text, List<Button> buttons);

  /**
   * Answers a button press, so the button stops spinning; the text shows briefly on the phone.
   *
   * @param pressId Telegram's id for the press
   * @param text short note, for example "Closing everything…"
   */
  void answerPress(String pressId, String text);

  /**
   * Replaces the text of an earlier message and removes its buttons, so a button cannot be pressed
   * twice.
   *
   * @param messageId the message
   * @param text its new text
   */
  void replace(long messageId, String text);
}
