package ai.tradepilot.journal.trace;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.journal.trace.CloseTrace.Path;
import ai.tradepilot.journal.trace.CloseTraceSource.CheckRow;
import ai.tradepilot.journal.trace.CloseTraceSource.CloseRow;
import ai.tradepilot.journal.trace.CloseTraceSource.FiredRow;
import ai.tradepilot.journal.trace.CloseTraceSource.IdeaRow;
import ai.tradepilot.journal.trace.CloseTraceSource.TradeRow;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * R11 acceptance: no setup, the AI passing, an expired idea, a veto, a failure and a fill each end
 * in their own stage, with the reason and the seconds from the close.
 */
class CloseTraceAssemblerTest {

  /** A 15m candle that opened here closed 15 minutes later, at 10:15. */
  private static final Instant OPEN = Instant.parse("2026-12-17T10:00:00Z");

  private static final Instant CLOSED = Instant.parse("2026-12-17T10:15:00Z");

  @Test
  void aCloseWithNoCodeSetupIsNotRead() {
    Path read = only(skip(1, "NO_CODE_SETUP", null));
    assertThat(read.stage()).isEqualTo(CloseStage.NOT_READ);
    assertThat(read.reason()).isEqualTo("NO_CODE_SETUP");
    assertThat(read.secondsFromClose()).isEqualTo(4);
  }

  @Test
  void aLateCloseIsNotRead() {
    assertThat(only(skip(1, "LATE_CLOSE", null)).stage()).isEqualTo(CloseStage.NOT_READ);
  }

  @Test
  void theAiPassingIsToldApartFromNoSetupAndFromAFailedRead() {
    assertThat(only(skip(1, "LOW_CONVICTION", 2100)).stage()).isEqualTo(CloseStage.PASSED);
    assertThat(only(skip(1, "AI_UNAVAILABLE", null)).stage()).isEqualTo(CloseStage.READ_FAILED);
  }

  @Test
  void theTraceCarriesReadTimeAndAiLatency() {
    CloseTrace trace = trace(List.of(skip(1, "LOW_CONVICTION", 2100)), List.of(), Map.of());
    assertThat(trace.closedAt()).isEqualTo(CLOSED);
    assertThat(trace.readSeconds()).isEqualTo(4);
    assertThat(trace.aiLatencyMs()).isEqualTo(2100);
    assertThat(trace.result()).isEqualTo("LOW_CONVICTION");
    assertThat(trace.detail()).isEqualTo("detail");
  }

  @Test
  void aSignalWithoutACheckIsNotChecked() {
    assertThat(only(signal(1)).stage()).isEqualTo(CloseStage.NOT_CHECKED);
  }

  @Test
  void aVetoedSignalCarriesItsCodes() {
    Path p =
        signalPath(
            Map.of(1L, new CheckRow(1, false, "DAILY_LOSS,RISK_TOO_SMALL", "EXCHANGE", at(6))),
            Map.of());
    assertThat(p.stage()).isEqualTo(CloseStage.VETOED);
    assertThat(p.reason()).isEqualTo("DAILY_LOSS,RISK_TOO_SMALL");
    assertThat(p.secondsFromClose()).isEqualTo(6);
  }

  @Test
  void anAllowedPaperSignalIsPaper() {
    Path p = signalPath(Map.of(1L, allowed("PAPER")), Map.of());
    assertThat(p.stage()).isEqualTo(CloseStage.PAPER);
  }

  @Test
  void anAllowedExchangeSignalWithNoOrderIsNotMistakenForPaper() {
    Path p = signalPath(Map.of(1L, allowed("EXCHANGE")), Map.of());
    assertThat(p.stage()).isEqualTo(CloseStage.NOT_CHECKED);
    assertThat(p.reason()).isEqualTo("Allowed, no order recorded");
  }

  @Test
  void aRefusedOrderIsASendFailure() {
    Path p =
        signalPath(
            Map.of(1L, allowed("EXCHANGE")),
            Map.of(1L, new TradeRow(1, "REJECTED", 0, at(7), null, "Insufficient margin")));
    assertThat(p.stage()).isEqualTo(CloseStage.SEND_FAILED);
    assertThat(p.reason()).isEqualTo("Insufficient margin");
    assertThat(p.secondsFromClose()).isEqualTo(7);
  }

  @Test
  void aWaitingOrderIsSentAndAnUnfilledEndIsNotFilled() {
    Map<Long, CheckRow> checks = Map.of(1L, allowed("EXCHANGE"));
    assertThat(
            signalPath(
                    checks, Map.of(1L, new TradeRow(1, "WAITING_FOR_ENTRY", 0, at(7), null, null)))
                .stage())
        .isEqualTo(CloseStage.SENT);
    assertThat(
            signalPath(checks, Map.of(1L, new TradeRow(1, "EXPIRED", 0, at(7), null, "Expired")))
                .stage())
        .isEqualTo(CloseStage.NOT_FILLED);
  }

  @Test
  void aFillIsTimedFromTheClose() {
    Path p =
        signalPath(
            Map.of(1L, allowed("EXCHANGE")),
            Map.of(1L, new TradeRow(1, "CLOSED", 3, at(7), at(65), null)));
    assertThat(p.stage()).isEqualTo(CloseStage.FILLED);
    assertThat(p.secondsFromClose()).isEqualTo(65);
  }

  @Test
  void eachIdeaAReadArmedGetsItsOwnPath() {
    CloseRow read = skip(1, "LOW_CONVICTION", 1500);
    List<IdeaRow> ideas =
        List.of(
            new IdeaRow(10, 1, "WAITING", null, null, null),
            new IdeaRow(11, 1, "EXPIRED", "Trigger not reached", at(2700), null),
            new IdeaRow(12, 1, "REPLACED", "Newer read", at(900), null),
            new IdeaRow(13, 1, "STOPPED_OUT_FIRST", "Stop hit first", at(300), null),
            new IdeaRow(14, 2, "EXPIRED", "another close's idea", at(10), null));
    List<Path> paths = trace(List.of(read), ideas, Map.of()).paths();
    assertThat(paths)
        .extracting(Path::kind)
        .containsExactly("READ", "IDEA", "IDEA", "IDEA", "IDEA");
    assertThat(paths)
        .extracting(Path::stage)
        .containsExactly(
            CloseStage.PASSED,
            CloseStage.WAITING,
            CloseStage.EXPIRED,
            CloseStage.REPLACED,
            CloseStage.REPLACED);
    assertThat(paths.get(2).reason()).isEqualTo("Trigger not reached");
    assertThat(paths.get(2).secondsFromClose()).isEqualTo(2700);
    assertThat(paths.get(2).ideaId()).isEqualTo(11L);
  }

  @Test
  void aFiredIdeaFollowsItsOwnDecisionToTheFill() {
    CloseRow read = skip(1, "LOW_CONVICTION", 1500);
    IdeaRow idea = new IdeaRow(10, 1, "FIRED", "Trigger traded", at(400), 50L);
    Map<Long, FiredRow> fired = Map.of(50L, new FiredRow(50, "SIGNAL", null, at(401)));
    List<CloseTrace> traces =
        CloseTraceAssembler.assemble(
            List.of(read),
            List.of(idea),
            fired,
            Map.of(50L, allowed("EXCHANGE")),
            Map.of(50L, new TradeRow(50, "OPEN", 2, at(402), at(410), null)));
    Path p = traces.getFirst().paths().get(1);
    assertThat(p.stage()).isEqualTo(CloseStage.FILLED);
    assertThat(p.secondsFromClose()).isEqualTo(410);
  }

  @Test
  void aFiredIdeaWhoseDecisionWasSkippedOrMissingSaysSo() {
    CloseRow read = skip(1, "LOW_CONVICTION", 1500);
    List<IdeaRow> ideas =
        List.of(
            new IdeaRow(10, 1, "FIRED", "Trigger traded", at(400), 50L),
            new IdeaRow(11, 1, "FIRED", "Not acted on", at(500), null));
    Map<Long, FiredRow> fired = Map.of(50L, new FiredRow(50, "SKIPPED", "STALE_PRICE", at(401)));
    List<Path> paths =
        CloseTraceAssembler.assemble(List.of(read), ideas, fired, Map.of(), Map.of())
            .getFirst()
            .paths();
    assertThat(paths.get(1).stage()).isEqualTo(CloseStage.PASSED);
    assertThat(paths.get(1).reason()).isEqualTo("STALE_PRICE");
    assertThat(paths.get(2).stage()).isEqualTo(CloseStage.NOT_CHECKED);
    assertThat(paths.get(2).reason()).isEqualTo("Not acted on");
  }

  /** The only path of a close with no ideas. */
  private static Path only(CloseRow row) {
    List<Path> paths = trace(List.of(row), List.of(), Map.of()).paths();
    assertThat(paths).hasSize(1);
    return paths.getFirst();
  }

  /** The read path of signal 1 with these checks and orders. */
  private static Path signalPath(Map<Long, CheckRow> checks, Map<Long, TradeRow> trades) {
    return CloseTraceAssembler.assemble(List.of(signal(1)), List.of(), Map.of(), checks, trades)
        .getFirst()
        .paths()
        .getFirst();
  }

  /** One trace with no checks or orders. */
  private static CloseTrace trace(
      List<CloseRow> closes, List<IdeaRow> ideas, Map<Long, FiredRow> fired) {
    return CloseTraceAssembler.assemble(closes, ideas, fired, Map.of(), Map.of()).getFirst();
  }

  /** A skipped read stored 4 s after the close. */
  private static CloseRow skip(long id, String reason, Integer latency) {
    return new CloseRow(id, "XAUTUSD", "15m", OPEN, at(4), "SKIPPED", reason, "detail", latency);
  }

  /** A signal stored 5 s after the close. */
  private static CloseRow signal(long id) {
    return new CloseRow(id, "BTCUSD", "15m", OPEN, at(5), "SIGNAL", null, null, 1800);
  }

  /** An allowed check 6 s after the close. */
  private static CheckRow allowed(String mode) {
    return new CheckRow(1, true, "", mode, at(6));
  }

  /** Seconds after the close. */
  private static Instant at(long seconds) {
    return CLOSED.plusSeconds(seconds);
  }
}
