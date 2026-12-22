package ai.tradepilot.risk.discipline;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.risk.quiet.HolidayMode;
import ai.tradepilot.risk.quiet.InMemoryQuietMarketRepository;
import ai.tradepilot.risk.quiet.QuietMarketSettings;
import ai.tradepilot.risk.quiet.QuietMarkets;
import ai.tradepilot.risk.sleep.SleepMode;
import ai.tradepilot.risk.sleep.SleepProperties;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A thin holiday halves the risk of new trades and never blocks them by itself (ADR-0119). */
class HolidaySizeTest extends DisciplineFixture {

  private QuietMarkets quiet;

  @BeforeEach
  void setUp() {
    quiet = new QuietMarkets(new InMemoryQuietMarketRepository(), clock);
    engine =
        new DisciplineEngine(
            repository,
            ledger,
            calendar,
            watchdog,
            user -> Optional.empty(),
            new SleepMode(sleepRepository, SleepProperties.defaults(), clock),
            DisciplineProperties.defaults(),
            clock,
            quiet);
  }

  @Test
  void christmasEveTradesAtHalfTheRiskAndTheNormalDayAtFull() {
    BigDecimal full = engine.evaluate(USER).settings().riskPct();

    clock.set(Instant.parse("2026-12-24T12:00:00Z"));
    DisciplineStatus eve = engine.evaluate(USER);

    assertThat(eve.active()).isTrue();
    assertThat(eve.holiday().name()).isEqualTo("Christmas Eve");
    assertThat(eve.settings().riskPct())
        .isEqualByComparingTo(full.divide(BigDecimal.TWO, 2, java.math.RoundingMode.DOWN));
  }

  @Test
  void withTheGuardOffAHolidayIsLikeAnyDay() {
    BigDecimal full = engine.evaluate(USER).settings().riskPct();
    quiet.change(new QuietMarketSettings(HolidayMode.OFF, true, true));

    clock.set(Instant.parse("2026-12-24T12:00:00Z"));

    assertThat(engine.evaluate(USER).settings().riskPct()).isEqualByComparingTo(full);
    assertThat(engine.evaluate(USER).holiday()).isNull();
  }
}
