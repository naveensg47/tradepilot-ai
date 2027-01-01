package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.indexes.Candle;
import ai.tradepilot.indexes.CandleArchive;
import ai.tradepilot.indexes.CandleInterval;
import ai.tradepilot.workshop.AdoptionStore;
import ai.tradepilot.workshop.Finding;
import ai.tradepilot.workshop.LeagueMember;
import ai.tradepilot.workshop.LeagueStore;
import ai.tradepilot.workshop.PlayedTrade;
import ai.tradepilot.workshop.SearchReport;
import ai.tradepilot.workshop.SearchRun;
import ai.tradepilot.workshop.SearchStore;
import ai.tradepilot.workshop.Slice;
import ai.tradepilot.workshop.StrategyAccount;
import ai.tradepilot.workshop.StrategyAccounts;
import ai.tradepilot.workshop.StrategyCard;
import ai.tradepilot.workshop.Verdict;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Integration test: Flyway V89 and everything the strategy workshop stores (ADR-0201). */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(PostgresTestContainer.class)
class StrategyWorkshopIT {

  private static final Instant NOW = Instant.parse("2027-01-04T05:00:00Z");

  @Autowired private SearchStore searches;
  @Autowired private AdoptionStore adoptions;
  @Autowired private LeagueStore league;
  @Autowired private CandleArchive archive;
  @Autowired private StrategyAccounts accounts;
  @Autowired private JdbcClient jdbc;

  /** Leaves the tables empty for other tests. */
  @AfterEach
  void cleanUp() {
    for (String table :
        List.of(
            "workshop_league_trade",
            "workshop_league_member",
            "workshop_adoption",
            "workshop_search",
            "index_candle")) {
      jdbc.sql("DELETE FROM " + table).update();
    }
  }

  @Test
  void bothBrokerAccountsPluggedIn() {
    assertThat(accounts.all())
        .extracting(StrategyAccount::key)
        .containsExactlyInAnyOrder("zerodha", "delta");
    assertThat(accounts.find("zerodha").orElseThrow().searches()).isTrue();
    assertThat(accounts.find("delta").orElseThrow().searches()).isFalse();
  }

  @Test
  void keepsAReportAndEndsInterruptedSearches() {
    long done = searches.start("test", NOW);
    searches.progress(done, "50 strategies tried");
    assertThat(searches.newest("test").orElseThrow().progress()).isEqualTo("50 strategies tried");
    SearchReport report = new SearchReport(50, NOW, NOW, List.of(finding()));
    searches.end(done, SearchRun.Status.DONE, "Done", report, NOW);
    assertThat(searches.newestDone("test").orElseThrow().report()).isEqualTo(report);

    searches.start("test", NOW);
    searches.failRunning(NOW);
    assertThat(searches.newest("test").orElseThrow().status()).isEqualTo(SearchRun.Status.FAILED);
    assertThat(searches.newestDone("test").orElseThrow().id()).isEqualTo(done);
  }

  @Test
  void oneStrategyPerPlace() {
    adoptions.adopt("test", card("A"), "Fine.", NOW);
    adoptions.adopt("test", card("B"), "Better.", NOW.plusSeconds(60));
    assertThat(adoptions.all("test"))
        .extracting(a -> a.card().kind() + " " + (a.endedAt() == null))
        .containsExactly("B true", "A false");
    assertThat(adoptions.all("test").getFirst().card()).isEqualTo(card("B"));
    assertThat(adoptions.end("test", "NIFTY50", TradingStyle.SCALP, NOW)).isTrue();
    assertThat(adoptions.end("test", "NIFTY50", TradingStyle.SCALP, NOW)).isFalse();
  }

  @Test
  void theLeagueOnlyAddsToItsRecord() {
    assertThat(league.join("test", card("A"), NOW)).isTrue();
    assertThat(league.join("test", card("A"), NOW)).isFalse();
    long id = league.members("test").getFirst().id();
    PlayedTrade first = trade(0, 0.5);
    league.add(id, List.of(first));
    league.add(id, List.of(trade(0, 9), trade(3600, -0.25)));
    league.leave(id, NOW);

    LeagueMember member = league.members("test").getFirst();
    assertThat(member.trades()).containsExactly(first, trade(3600, -0.25));
    assertThat(member.active()).isFalse();
    assertThat(league.members("other")).isEmpty();
  }

  @Test
  void storedCandlesStayAsTheyAre() {
    Candle candle = new Candle(NOW, 1, 3, 0.5, 2);
    archive.keep("^TEST", CandleInterval.M5, List.of(candle));
    archive.keep("^TEST", CandleInterval.M5, List.of(new Candle(NOW, 9, 9, 9, 9)));
    assertThat(archive.load("^TEST", CandleInterval.M5)).containsExactly(candle);
    assertThat(archive.load("^TEST", CandleInterval.H1)).isEmpty();
  }

  private static PlayedTrade trade(long after, double r) {
    Instant at = NOW.plusSeconds(after);
    return new PlayedTrade(at, at.plusSeconds(600), -1, 25_000, 24_950, r, 0.01, "TARGET");
  }

  private static Finding finding() {
    Slice slice = new Slice(30, 17, 0.1, 3, 1.5);
    return new Finding(
        card("A"),
        Verdict.PROMISING,
        NOW,
        NOW,
        NOW,
        slice,
        slice,
        null,
        List.of(new Finding.Check("BEATS_LUCK", false, "Too few trades.")),
        List.of(new Finding.Point(5, 0.5)));
  }

  private static StrategyCard card(String kind) {
    return StrategyCard.of(
        "NIFTY50", TradingStyle.SCALP, kind, "5m", "In.", "Out.", Map.of("kind", kind));
  }
}
