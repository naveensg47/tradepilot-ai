package ai.tradepilot.context.impact;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Unit tests of {@link NewsImpactService} on the files that ship with the app. */
class NewsImpactServiceTest {

  private final NewsImpactService service = new NewsImpactService();

  @Test
  void everyKindWasMeasuredInBothMarkets() {
    assertThat(service.all())
        .extracting(KindImpact::kind)
        .containsExactlyInAnyOrder(NewsKind.values());
    assertThat(service.all())
        .allSatisfy(k -> {
          assertThat(k.markets())
              .extracting(MarketImpact::symbol)
              .containsExactly("BTCUSD", "XAUTUSD");
          assertThat(k.markets()).allMatch(m -> m.count() >= 20);
        });
  }

  @Test
  void onlyInflationJobsAndTheFedAreBig() {
    assertThat(service.all())
        .filteredOn(k -> k.level() == ImpactLevel.BIG)
        .extracting(KindImpact::kind)
        .containsExactlyInAnyOrder(NewsKind.FOMC, NewsKind.CPI, NewsKind.JOBS);
  }

  @Test
  void releasesAreNewestFirst() {
    List<Instant> times =
        service.of("US CPI m/m").orElseThrow().releases().stream().map(PastRelease::time).toList();

    assertThat(times).isSortedAccordingTo((a, b) -> b.compareTo(a));
    assertThat(times.getFirst()).isEqualTo("2026-12-10T13:30:00Z");
  }

  @Test
  void tellsTheAiHowFarItUsuallyMoves() {
    assertThat(service.line("US Core CPI m/m", "BTCUSD"))
        .hasValueSatisfying(l ->
            assertThat(l)
                .startsWith("- past effect of US inflation (CPI) here (35 releases since 2024)")
                .contains("%"));
    assertThat(service.line("US Fed Chair Speaks", "BTCUSD")).isEmpty();
    assertThat(service.line("US CPI m/m", "ETHUSD")).isEmpty();
  }

  @Test
  void summarisesOneMarket() {
    Instant t = Instant.parse("2026-01-01T00:00:00Z");
    MarketImpact m =
        MarketImpact.of(
            "BTCUSD",
            List.of(
                new PastRelease(t, "BTCUSD", 0.2, 0.4, 0.3, 0.1),
                new PastRelease(t.plusSeconds(60), "BTCUSD", 0.3, 1.0, -0.8, 0.1),
                new PastRelease(t.plusSeconds(120), "BTCUSD", 0.4, 0.6, 0.1, 0.1)),
            0.2,
            0.5);

    assertThat(m.first15()).isEqualTo(0.3);
    assertThat(m.hour()).isEqualTo(0.6);
    assertThat(m.upAfterHour()).isEqualTo(2);
    assertThat(m.largest().max60()).isEqualTo(1.0);
    assertThat(m.level()).isEqualTo(ImpactLevel.SOME);
  }
}
