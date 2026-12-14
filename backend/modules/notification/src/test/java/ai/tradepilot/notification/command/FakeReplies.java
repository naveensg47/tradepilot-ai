package ai.tradepilot.notification.command;

import java.util.ArrayList;
import java.util.List;

/** Test double for {@link BotReplies}: records every answer. */
final class FakeReplies implements BotReplies {

  /** Plain messages, in order. */
  final List<String> sent = new ArrayList<>();

  /** Messages that came with buttons, in order. */
  final List<String> withButtons = new ArrayList<>();

  /** The buttons of the last message with buttons. */
  List<Button> lastButtons = List.of();

  /** Short answers to button presses. */
  final List<String> pressAnswers = new ArrayList<>();

  /** Replaced message texts. */
  final List<String> replaced = new ArrayList<>();

  /** {@inheritDoc} */
  @Override
  public void send(String text) {
    sent.add(text);
  }

  /** {@inheritDoc} */
  @Override
  public void sendWithButtons(String text, List<Button> buttons) {
    withButtons.add(text);
    lastButtons = buttons;
  }

  /** {@inheritDoc} */
  @Override
  public void answerPress(String pressId, String text) {
    pressAnswers.add(text);
  }

  /** {@inheritDoc} */
  @Override
  public void replace(long messageId, String text) {
    replaced.add(text);
  }
}
