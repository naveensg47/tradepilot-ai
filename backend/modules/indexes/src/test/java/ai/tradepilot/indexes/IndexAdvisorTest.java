package ai.tradepilot.indexes;

import static ai.tradepilot.indexes.Fixtures.FRIDAY;
import static ai.tradepilot.indexes.Fixtures.bar;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.tradepilot.indexes.IndexSuggestion.State;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Tests the daily check from prices to stored suggestions and events. */
class IndexAdvisorTest {

  private static final LocalDate MONDAY = FRIDAY.plusDays(3);

  private final Memory stored = new Memory();
  private final List<State> announced = new ArrayList<>();
  private String now;
  private List<DayBar> days = Fixtures.quietBefore(FRIDAY);

  @Test
  void suggestsAfterTheCloseStartsAtTheOpenAndEndsAtTheTarget() {
    days.add(bar(FRIDAY, "25000", "25200", "25000", "25150"));
    check("2027-01-01T10:10:00Z");
    assertThat(stored.rows).as("the day is not over yet").isEmpty();

    check("2027-01-01T10:20:00Z");
    check("2027-01-02T10:20:00Z");
    assertThat(announced).as("once only").containsExactly(State.WAITING);

    days.add(bar(MONDAY, "25200", "25250", "25150", "25240"));
    check("2027-01-04T03:50:00Z");
    assertThat(announced).as("the open is not settled yet").hasSize(1);
    check("2027-01-04T04:05:00Z");
    days.set(days.size() - 1, bar(MONDAY, "25200", "25700", "25150", "25650"));
    IndexAdvisor.MarketView view = check("2027-01-04T06:00:00Z");

    assertThat(announced).containsExactly(State.WAITING, State.RUNNING, State.TARGET);
    assertThat(stored.rows.getFirst().netPoints()).isPositive();
    assertThat(view.last()).isEqualByComparingTo("25650");
    assertThat(view.note()).contains("too late");
  }

  @Test
  void makesNoSuggestionOnceTheMarketHasOpenedAgain() {
    days.add(bar(FRIDAY, "25000", "25200", "25000", "25150"));
    assertThat(check("2027-01-04T04:00:00Z").note()).contains("too late");
    assertThat(stored.rows).isEmpty();
  }

  @Test
  void waitsWhenTheFeedLacksTheLastDay() {
    assertThat(check("2027-01-01T11:00:00Z").note()).contains("does not have the last trading day");
  }

  @Test
  void aFailingFeedKeepsTheLastPrice() {
    days.add(bar(FRIDAY, "25000", "25100", "24950", "25050"));
    now = "2027-01-01T11:00:00Z";
    IndexAdvisor advisor = advisor();
    advisor.refresh();
    assertThat(advisor.markets().getFirst().note()).contains("Waiting for a daily close");
    days = null;
    advisor.refresh();
    assertThat(advisor.markets().getFirst().note()).as("nothing new to read").contains("Waiting");
    now = "2027-01-04T05:00:00Z";
    advisor.refresh();
    assertThat(advisor.markets().getFirst().note()).contains("could not be read");
    assertThat(advisor.markets().getFirst().last()).isEqualByComparingTo("25050");
  }

  /** Runs one check at a moment and returns what it found. */
  private IndexAdvisor.MarketView check(String at) {
    now = at;
    IndexAdvisor advisor = advisor();
    advisor.refresh();
    return advisor.markets().getFirst();
  }

  /** An advisor whose clock shows {@link #now}. */
  private IndexAdvisor advisor() {
    Clock clock = mock(Clock.class);
    when(clock.instant()).thenAnswer(call -> Instant.parse(now));
    return new IndexAdvisor(
        symbol -> List.copyOf(days),
        Fixtures.settings(),
        stored,
        event -> announced.add(((IndexSuggestionEvent) event).suggestion().state()),
        clock);
  }

  /** Keeps suggestions in a list, with the same uniqueness as the table. */
  private static final class Memory implements IndexSuggestionRepository {

    private final List<IndexSuggestion> rows = new ArrayList<>();

    @Override
    public Optional<IndexSuggestion> add(IndexSuggestion s) {
      if (rows.stream().anyMatch(r -> r.signalDay().equals(s.signalDay()))) {
        return Optional.empty();
      }
      rows.add(s);
      return Optional.of(s);
    }

    @Override
    public void update(IndexSuggestion s) {
      rows.replaceAll(r -> r.signalDay().equals(s.signalDay()) ? s : r);
    }

    @Override
    public Optional<IndexSuggestion> live(String market) {
      return rows.stream().filter(r -> r.state().live()).findFirst();
    }

    @Override
    public List<IndexSuggestion> all() {
      return rows;
    }
  }
}
