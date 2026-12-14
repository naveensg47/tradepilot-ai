package ai.tradepilot.notification.command;

import java.time.Instant;

/**
 * Something the bot received from Telegram, already read out of Telegram's JSON. Only two kinds
 * matter: a typed command and a press on one of the bot's buttons.
 */
public sealed interface Incoming {

  /**
   * @return the chat it came from
   */
  long chatId();

  /**
   * @return Telegram's chat type: {@code private}, {@code group}, {@code supergroup} or {@code
   *     channel}
   */
  String chatType();

  /**
   * @return the Telegram user who sent it
   */
  long fromId();

  /**
   * A text message, for example {@code /panic}.
   *
   * @param chatId the chat it came from
   * @param chatType Telegram's chat type
   * @param fromId the sender
   * @param text the message text
   * @param sentAt when Telegram received it
   */
  record Command(long chatId, String chatType, long fromId, String text, Instant sentAt)
      implements Incoming {}

  /**
   * A press on an inline button (Telegram's {@code callback_query}).
   *
   * @param pressId Telegram's id for the press; it must be answered so the button stops spinning
   * @param chatId the chat of the message with the button
   * @param chatType Telegram's chat type
   * @param fromId who pressed
   * @param messageId the message with the button, so it can be edited
   * @param data what the button carries, for example {@code panic:Xy12}
   */
  record ButtonPress(
      String pressId, long chatId, String chatType, long fromId, long messageId, String data)
      implements Incoming {}
}
