package ai.tradepilot.signal.whatif;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.signal.scorecard.CallResult;
import ai.tradepilot.signal.scorecard.Prediction;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** The "what if" replay and its findings (ADR-0058). */
class WhatIfCalculatorTest {

  private static final Instant MONDAY_09_UTC = Instant.parse("2026-12-07T09:00:00Z");
  private static final Instant SINCE = MONDAY_09_UTC.minus(Duration.ofDays(1));

  private long nextId = 1;

  @Test
  void everyCallAddsUpRealResultsInR() {
    List<Prediction> calls =
        List.of(
            call("BTCUSD", 4, CallResult.WIN, "300", 2, 0),
            call("BTCUSD", 4, CallResult.LOSS, "-200", 0, 1),
            call("BTCUSD", 4, CallResult.FLAT, "0", 1, 2),
            missed(),
            waiting());

    WhatIfReport report = WhatIfCalculator.compute(calls, Set.of(), 8, SINCE, 7);

    Scenario every = byKey(report).get("every");
    assertThat(report.finishedCalls()).isEqualTo(3);
    assertThat(report.missedCalls()).isEqualTo(1);
    assertThat(report.openCalls()).isEqualTo(1);
    assertThat(every.calls()).isEqualTo(3);
    assertThat(every.wins()).isEqualTo(1);
    assertThat(every.losses()).isEqualTo(1);
    assertThat(every.totalR()).isEqualByComparingTo("0.50");
    assertThat(every.averageR()).isEqualByComparingTo("0.17");
    assertThat(every.maxDrawdownR()).isEqualByComparingTo("1.00");
    assertThat(report.findings()).singleElement().asString().contains("too few");
  }

  @Test
  void exitRulesAreEstimatedFromTheHighestTargetReached() {
    // risk 200, TP1 200 away (1 R), TP2 400 away (2 R).
    List<Prediction> calls =
        List.of(
            call("BTCUSD", 4, CallResult.WIN, "100", 1, 0), // TP1 then break-even
            call("BTCUSD", 4, CallResult.WIN, "300", 2, 1), // TP2 reached
            call("BTCUSD", 4, CallResult.LOSS, "-200", 0, 2)); // stopped

    Map<String, Scenario> s = byKey(WhatIfCalculator.compute(calls, Set.of(), 8, SINCE, 7));

    assertThat(s.get("exit-tp1").totalR()).isEqualByComparingTo("1.00"); // 1 + 1 - 1
    assertThat(s.get("exit-tp2").totalR()).isEqualByComparingTo("1.00"); // 0 + 2 - 1
    assertThat(s.get("exit-tp1").estimate()).isTrue();
    assertThat(s.get("every").estimate()).isFalse();
  }

  @Test
  void findsThatHighConvictionAndSkippedCallsDidBetter() {
    List<Prediction> calls = new ArrayList<>();
    for (int i = 0; i < 8; i++) {
      calls.add(call("XAUTUSD", 5, CallResult.WIN, "300", 2, i)); // +1.5 R, not traded
    }
    List<Long> traded = new ArrayList<>();
    for (int i = 0; i < 8; i++) {
      Prediction p =
          call(
              "XAUTUSD",
              2,
              i % 2 == 0 ? CallResult.LOSS : CallResult.WIN,
              i % 2 == 0 ? "-200" : "100",
              i % 2 == 0 ? 0 : 1,
              10 + i); // avg -0.25 R
      calls.add(p);
      traded.add(p.decisionId());
    }

    WhatIfReport report = WhatIfCalculator.compute(calls, Set.copyOf(traded), 8, SINCE, 7);

    assertThat(report.findings())
        .anySatisfy(f -> assertThat(f).startsWith("Conviction 4-5 only averaged +1.50 R"))
        .anySatisfy(f ->
            assertThat(f)
                .startsWith("Only calls it did not trade averaged +1.50 R")
                .endsWith("The entry filters may be turning down good calls."));
    assertThat(report.findings()).hasSizeLessThanOrEqualTo(WhatIfCalculator.MAX_FINDINGS);
  }

  @Test
  void sessionsFollowTheUtcHourOfTheCall() {
    assertThat(WhatIfCalculator.Session.of(Instant.parse("2026-12-07T03:00:00Z")))
        .isEqualTo(WhatIfCalculator.Session.ASIA);
    assertThat(WhatIfCalculator.Session.of(Instant.parse("2026-12-07T08:00:00Z")))
        .isEqualTo(WhatIfCalculator.Session.LONDON);
    assertThat(WhatIfCalculator.Session.of(Instant.parse("2026-12-07T14:30:00Z")))
        .isEqualTo(WhatIfCalculator.Session.NEW_YORK);
    assertThat(WhatIfCalculator.Session.of(Instant.parse("2026-12-07T22:00:00Z")))
        .isEqualTo(WhatIfCalculator.Session.LATE);
  }

  @Test
  void messageNamesInstrumentsAndSaysNothingChangesByItself() {
    List<Prediction> calls = List.of(call("XAUTUSD", 4, CallResult.WIN, "300", 2, 0));
    String text =
        WhatIfText.message(
            WhatIfCalculator.compute(calls, Set.of(), 8, SINCE, 7), Map.of("XAUTUSD", "Gold"));

    assertThat(text)
        .contains("last 7 days")
        .contains("Gold only: 1 call, 100% won, +1.50 R")
        .contains("Exit everything at Target 1 (estimate)")
        .contains("nothing changes by itself")
        .doesNotContain("XAUTUSD");
    assertThat(text.length()).isLessThan(4000);
  }

  /** Scenarios by key. */
  private static Map<String, Scenario> byKey(WhatIfReport report) {
    return report.scenarios().stream().collect(Collectors.toMap(Scenario::key, s -> s));
  }

  /** A long call: entry 1000, stop 800 (200 risk), TP1 1200, TP2 1400, made hour h after start. */
  private Prediction call(
      String symbol, int conviction, CallResult result, String points, int bestTarget, int h) {
    return new Prediction(
        nextId++,
        symbol,
        MONDAY_09_UTC.plus(Duration.ofHours(h)),
        "LONG",
        "BREAKOUT",
        conviction,
        new BigDecimal("1000"),
        new BigDecimal("800"),
        new BigDecimal("1200"),
        new BigDecimal("1400"),
        new BigDecimal("1600"),
        new BigDecimal("200"),
        new BigDecimal("200"),
        result,
        bestTarget,
        new BigDecimal(points),
        null,
        null);
  }

  private Prediction missed() {
    return call("BTCUSD", 3, CallResult.MISSED, "0", 0, 5);
  }

  private Prediction waiting() {
    return new Prediction(
        nextId++,
        "BTCUSD",
        MONDAY_09_UTC,
        "SHORT",
        "BREAKOUT",
        3,
        BigDecimal.TEN,
        BigDecimal.ONE,
        BigDecimal.ONE,
        null,
        null,
        BigDecimal.ONE,
        BigDecimal.ONE,
        CallResult.WAITING,
        0,
        null,
        null,
        null);
  }
}
