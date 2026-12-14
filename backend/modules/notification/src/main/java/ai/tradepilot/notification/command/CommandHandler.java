package ai.tradepilot.notification.command;

import ai.tradepilot.notification.AlertSettings;
import ai.tradepilot.risk.discipline.KillSummary;
import ai.tradepilot.risk.discipline.KillSwitch;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Answers the trader's phone commands (ADR-0051).
 *
 * <ul>
 *   <li>{@code /status}: autopilot state, today's result and what is open on Delta.
 *   <li>{@code /panic}: shows what is open and a "Yes, close everything" button that works once,
 *       for 60 s. Pressing it runs the same {@link KillSwitch} as the web button.
 *   <li>{@code /start}, {@code /help}: the list of commands.
 * </ul>
 *
 * <p>Only the trader's own private chat (the chat id in {@code .env}) is obeyed; anything else is
 * ignored without an answer, so a stranger who finds the bot learns nothing. Commands older than
 * {@code max-age} are ignored too. The panic button needs two steps on purpose: a stray tap on a
 * phone must never close real positions.
 */
@Service
public class CommandHandler {

  private static final Logger log = LoggerFactory.getLogger(CommandHandler.class);

  /** Button data prefix for "Yes, close everything". */
  static final String PANIC = "panic:";

  /** Button data prefix for "No, keep trading". */
  static final String KEEP = "keep:";

  private static final String HELP =
      """
      TradePilot commands:
      /status – is the autopilot on, today's result, what is open
      /debrief – the latest morning report
      /whatif – the week's calls replayed under other rules
      /panic – close everything and stop the autopilot (asks you to confirm)
      Alerts arrive here by themselves; choose them in Settings › Alerts.\
      """;

  private final CommandAccount account;
  private final AccountReport report;
  private final ReportTexts reports;
  private final KillSwitch killSwitch;
  private final PanicConfirmations confirmations;
  private final CommandSettings settings;
  private final AlertSettings alertSettings;
  private final Clock clock;

  /**
   * @param account which account the commands act on
   * @param report writes the answers
   * @param reports the morning report and the "what if" report
   * @param killSwitch the panic button
   * @param confirmations one-time codes for the confirm button
   * @param settings command age and confirm window
   * @param alertSettings the trader's chat id
   * @param clock time source
   */
  public CommandHandler(
      CommandAccount account,
      AccountReport report,
      ReportTexts reports,
      KillSwitch killSwitch,
      PanicConfirmations confirmations,
      CommandSettings settings,
      AlertSettings alertSettings,
      Clock clock) {
    this.account = account;
    this.report = report;
    this.reports = reports;
    this.killSwitch = killSwitch;
    this.confirmations = confirmations;
    this.settings = settings;
    this.alertSettings = alertSettings;
    this.clock = clock;
  }

  /**
   * Handles one incoming message or button press.
   *
   * @param incoming what arrived
   * @param replies where answers go
   */
  public void handle(Incoming incoming, BotReplies replies) {
    if (!fromTrader(incoming)) {
      log.warn(
          "Ignored a Telegram {} from chat {} ({}): not the trader's private chat",
          incoming instanceof Incoming.Command ? "message" : "button press",
          incoming.chatId(),
          incoming.chatType());
      return;
    }
    switch (incoming) {
      case Incoming.Command c -> command(c, replies);
      case Incoming.ButtonPress p -> press(p, replies);
    }
  }

  /** A typed command. */
  private void command(Incoming.Command c, BotReplies replies) {
    if (c.sentAt().isBefore(clock.instant().minus(settings.maxAge()))) {
      log.info("Ignored a Telegram command sent at {}: too old", c.sentAt());
      return;
    }
    String name = name(c.text());
    log.info("Telegram command {}", name.isEmpty() ? "(text)" : name);
    switch (name) {
      case "/status" -> withAccount(replies, user -> replies.send(report.status(user)));
      case "/debrief" -> replies.send(reports.debrief());
      case "/whatif" -> replies.send(reports.whatIf());
      case "/panic" -> withAccount(replies, user -> askToConfirm(user, replies));
      case "/start", "/help" -> replies.send(HELP);
      default -> replies.send("I only know a few commands.\n\n" + HELP);
    }
  }

  /** Shows what is open and the two buttons. */
  private void askToConfirm(UUID user, BotReplies replies) {
    String code = confirmations.issue();
    List<String> lines = new ArrayList<>();
    lines.add("⚠️ Close everything and stop the autopilot?");
    lines.add("");
    lines.addAll(report.exposure(user));
    lines.add("");
    lines.add(
        "Yes closes every open trade at market price, cancels every waiting order and keeps"
            + " new trades off until you resume in the app (it restarts at midnight).");
    lines.add("The button works for " + settings.confirmFor().toSeconds() + " seconds.");
    replies.sendWithButtons(
        String.join("\n", lines),
        List.of(
            new BotReplies.Button("🛑 Yes, close everything", PANIC + code),
            new BotReplies.Button("No, keep trading", KEEP + code)));
  }

  /** A press on one of the two buttons. */
  private void press(Incoming.ButtonPress p, BotReplies replies) {
    String data = p.data() == null ? "" : p.data();
    if (data.startsWith(KEEP)) {
      confirmations.use(data.substring(KEEP.length()));
      replies.answerPress(p.pressId(), "Nothing changed");
      replies.replace(p.messageId(), "👍 Kept trading. Nothing was closed.");
      log.info("Panic cancelled from Telegram");
      return;
    }
    if (!data.startsWith(PANIC)) {
      replies.answerPress(p.pressId(), "Unknown button");
      return;
    }
    if (!confirmations.use(data.substring(PANIC.length()))) {
      replies.answerPress(p.pressId(), "This button has expired");
      replies.replace(
          p.messageId(), "⌛ That button expired, so nothing was closed. Send /panic again.");
      log.info("Expired panic button pressed; nothing done");
      return;
    }
    Optional<UUID> user = account.resolve();
    if (user.isEmpty()) {
      replies.answerPress(p.pressId(), "No account found");
      replies.replace(p.messageId(), noAccount());
      return;
    }
    replies.answerPress(p.pressId(), "Closing everything…");
    replies.replace(p.messageId(), "⏳ Closing everything…");
    log.warn("Panic confirmed from Telegram for user {}", user.get());
    KillSummary summary = killSwitch.kill(user.get());
    replies.send(report.afterPanic(summary));
  }

  /** Runs an action for the account, or says that none is clear. */
  private void withAccount(BotReplies replies, Consumer<UUID> action) {
    account.resolve().ifPresentOrElse(action, () -> replies.send(noAccount()));
  }

  /**
   * Only the private chat whose id is in {@code .env}, from that same person. In a private chat
   * Telegram's chat id is the user's id, so both must match.
   */
  private boolean fromTrader(Incoming incoming) {
    String trader = alertSettings.telegram().chatId();
    String chat = Long.toString(incoming.chatId());
    return "private".equals(incoming.chatType())
        && chat.equals(trader)
        && incoming.fromId() == incoming.chatId();
  }

  /** The command word, lower case and without a {@code @BotName} suffix. */
  static String name(String text) {
    if (text == null || !text.startsWith("/")) {
      return "";
    }
    String word = text.strip().split("\\s+", 2)[0];
    int at = word.indexOf('@');
    return (at < 0 ? word : word.substring(0, at)).toLowerCase(Locale.ROOT);
  }

  /** Said when it is not clear which account to act on. */
  private static String noAccount() {
    return "I can't tell which account to act on: no account trades on Delta and there is more"
        + " than one account. Use the Panic page in the app instead.";
  }
}
