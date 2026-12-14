package ai.tradepilot.journal.notes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Saving, cleaning, removing and ownership of trade notes. */
class TradeNoteServiceTest {

  private static final UUID ME = UUID.randomUUID();
  private static final UUID OTHER = UUID.randomUUID();
  private final Store store = new Store();
  private final TradeNoteService service =
      new TradeNoteService(
          store, Clock.fixed(Instant.parse("2026-12-14T08:00:00Z"), ZoneOffset.UTC));

  @Test
  void savesCleanTagsAndRemovesWhenEmpty() {
    TradeNote saved =
        service
            .save(ME, 7, "  Stopped by the CPI spike ", List.of(" News ", "late entry", "news"))
            .orElseThrow();

    assertThat(saved.note()).isEqualTo("Stopped by the CPI spike");
    assertThat(saved.tags()).containsExactly("news", "late-entry");
    assertThat(service.find(ME, 7)).contains(saved);

    assertThat(service.save(ME, 7, " ", List.of())).isEmpty();
    assertThat(service.find(ME, 7)).isEmpty();
  }

  @Test
  void refusesOtherPeoplesTradesAndOversizedInput() {
    assertThatThrownBy(() -> service.save(OTHER, 7, "x", List.of()))
        .isInstanceOf(TradeNoteService.UnknownTradeException.class);
    assertThatThrownBy(() -> service.save(ME, 7, "x".repeat(1001), List.of()))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> service.save(ME, 7, "x", List.of("a", "b", "c", "d", "e", "f")))
        .hasMessageContaining("At most 5 tags");
    assertThatThrownBy(() -> service.save(ME, 7, "x", List.of("y".repeat(25))))
        .hasMessageContaining("24 characters");
  }

  /** In-memory store: trade 7 belongs to ME. */
  private static final class Store implements TradeNoteRepository {
    private final Map<Long, TradeNote> notes = new HashMap<>();

    @Override
    public boolean ownsTrade(UUID userId, long tradeId) {
      return userId.equals(ME) && tradeId == 7;
    }

    @Override
    public Optional<TradeNote> find(UUID userId, long tradeId) {
      return Optional.ofNullable(notes.get(tradeId));
    }

    @Override
    public List<TradeNote> findAll(UUID userId, List<Long> tradeIds) {
      return tradeIds.stream().map(notes::get).filter(java.util.Objects::nonNull).toList();
    }

    @Override
    public void save(UUID userId, TradeNote note) {
      notes.put(note.tradeId(), note);
    }

    @Override
    public void delete(UUID userId, long tradeId) {
      notes.remove(tradeId);
    }

    @Override
    public List<TradeNote> changedSince(UUID userId, Instant since, int limit) {
      return List.copyOf(notes.values());
    }
  }
}
