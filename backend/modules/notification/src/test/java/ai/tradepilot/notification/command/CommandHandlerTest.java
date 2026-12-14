package ai.tradepilot.notification.command;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.notification.TestSettings;
import ai.tradepilot.risk.discipline.KillSummary;
import ai.tradepilot.risk.discipline.KillSwitch;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link CommandHandler}: only the trader's chat is obeyed, and the panic button
 * needs a fresh, single-use confirmation.
 */
class CommandHandlerTest {

  private static final long TRADER = 42; // TestSettings chat id
  private static final UUID USER = UUID.randomUUID();

  private final MutableClock clock = new MutableClock(Instant.parse("2026-12-14T10:00:00Z"));
  private final CommandSettings settings =
      new CommandSettings(
          true, Duration.ofSeconds(25), Duration.ofSeconds(60), Duration.ofMinutes(2));
  private final KillSwitch killSwitch = mock(KillSwitch.class);
  private final AccountReport report = mock(AccountReport.class);
  private final CommandAccount account = mock(CommandAccount.class);
  private final ReportTexts reports = mock(ReportTexts.class);
  private final FakeReplies replies = new FakeReplies();
  private CommandHandler handler;

  @BeforeEach
  void setUp() {
    when(account.resolve()).thenReturn(Optional.of(USER));
    when(report.status(USER)).thenReturn("status text");
    when(report.exposure(USER)).thenReturn(List.of("Open on Delta testnet:", "• Gold long 3"));
    when(report.afterPanic(any())).thenReturn("stopped text");
    when(killSwitch.kill(USER))
        .thenReturn(new KillSummary(clock.instant(), List.of(), List.of(), List.of(), "resume"));
    handler =
        new CommandHandler(
            account,
            report,
            reports,
            killSwitch,
            new PanicConfirmations(settings, clock),
            settings,
            TestSettings.settings(),
            clock);
  }

  @Test
  void debriefAndWhatIfAnswerWithTheReports() {
    when(reports.debrief()).thenReturn("morning text");
    when(reports.whatIf()).thenReturn("what-if text");

    handler.handle(command("/debrief"), replies);
    handler.handle(command("/whatif@TradePilotBot"), replies);

    assertThat(replies.sent).containsExactly("morning text", "what-if text");
  }

  @Test
  void statusAnswersTheTrader() {
    handler.handle(command("/status"), replies);

    assertThat(replies.sent).containsExactly("status text");
  }

  @Test
  void strangersAndGroupsAreIgnoredWithoutAnAnswer() {
    handler.handle(new Incoming.Command(7, "private", 7, "/panic", clock.instant()), replies);
    handler.handle(
        new Incoming.Command(TRADER, "group", TRADER, "/panic", clock.instant()), replies);
    handler.handle(new Incoming.Command(TRADER, "private", 9, "/status", clock.instant()), replies);

    assertThat(replies.sent).isEmpty();
    assertThat(replies.withButtons).isEmpty();
  }

  @Test
  void panicAsksFirstAndClosesOnlyOnceAfterYes() {
    handler.handle(command("/panic@TradePilotBot"), replies);

    assertThat(replies.withButtons.getFirst())
        .contains("Close everything", "Gold long 3", "60 seconds");
    verify(killSwitch, never()).kill(any());

    String yes = replies.lastButtons.getFirst().data();
    handler.handle(press(yes), replies);
    handler.handle(press(yes), replies);

    verify(killSwitch, times(1)).kill(USER);
    assertThat(replies.sent).containsExactly("stopped text");
    assertThat(replies.replaced).last().asString().contains("expired");
  }

  @Test
  void anExpiredButtonClosesNothing() {
    handler.handle(command("/panic"), replies);
    clock.advance(Duration.ofSeconds(61));

    handler.handle(press(replies.lastButtons.getFirst().data()), replies);

    verify(killSwitch, never()).kill(any());
    assertThat(replies.pressAnswers).containsExactly("This button has expired");
  }

  @Test
  void keepTradingCancelsTheButton() {
    handler.handle(command("/panic"), replies);
    String yes = replies.lastButtons.getFirst().data();

    handler.handle(press(replies.lastButtons.get(1).data()), replies);
    handler.handle(press(yes), replies);

    verify(killSwitch, never()).kill(any());
    assertThat(replies.replaced.getFirst()).contains("Kept trading");
  }

  @Test
  void aMadeUpCodeClosesNothing() {
    handler.handle(press(CommandHandler.PANIC + "guessed-code"), replies);

    verify(killSwitch, never()).kill(any());
  }

  @Test
  void anOldCommandIsIgnored() {
    handler.handle(
        new Incoming.Command(
            TRADER, "private", TRADER, "/panic", clock.instant().minus(Duration.ofMinutes(3))),
        replies);

    assertThat(replies.withButtons).isEmpty();
  }

  @Test
  void unknownTextGetsTheHelp() {
    handler.handle(command("hello"), replies);

    assertThat(replies.sent.getFirst()).contains("/status", "/panic");
  }

  @Test
  void noClearAccountMeansNoAction() {
    when(account.resolve()).thenReturn(Optional.empty());

    handler.handle(command("/panic"), replies);

    assertThat(replies.withButtons).isEmpty();
    assertThat(replies.sent.getFirst()).contains("can't tell which account");
  }

  @Test
  void commandNamesIgnoreTheBotSuffixAndCase() {
    assertThat(CommandHandler.name("/Panic@TradePilotBot now")).isEqualTo("/panic");
    assertThat(CommandHandler.name("panic")).isEmpty();
  }

  private Incoming.Command command(String text) {
    return new Incoming.Command(TRADER, "private", TRADER, text, clock.instant());
  }

  private static Incoming.ButtonPress press(String data) {
    return new Incoming.ButtonPress("press-1", TRADER, "private", TRADER, 100, data);
  }

  /** A clock the test moves by hand. */
  private static final class MutableClock extends Clock {

    private Instant now;

    MutableClock(Instant start) {
      this.now = start;
    }

    void advance(Duration d) {
      now = now.plus(d);
    }

    @Override
    public ZoneId getZone() {
      return ZoneOffset.UTC;
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return this;
    }

    @Override
    public Instant instant() {
      return now;
    }
  }
}
