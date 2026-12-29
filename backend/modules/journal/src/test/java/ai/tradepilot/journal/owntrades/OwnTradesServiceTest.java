package ai.tradepilot.journal.owntrades;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Recognising, refusing, replacing and deleting files. */
class OwnTradesServiceTest {

  private static final UUID ME = UUID.randomUUID();
  private final Store store = new Store();
  private final OwnTradesService service =
      new OwnTradesService(
          store, Clock.fixed(Instant.parse("2026-01-10T08:00:00Z"), ZoneOffset.UTC));
  private final HistoryFiles files =
      new HistoryFiles()
          .order("2026-01-05 09:59:00", "buy", "", "entry")
          .trade("2026-01-05 10:00:00", "2026-01-05 10:05:00", 1000, 50000, 50010)
          .order("2026-01-05 10:05:00", "sell", "49900", "stop");

  @Test
  void takesFilesInAnyOrderAndAddsLaterOnes() {
    assertThat(service.report(ME)).isEmpty();
    assertThat(service.upload(ME, List.of("\uFEFF" + files.fills().replace("\n", "\r\n"))).files())
        .containsExactly(HistoryFileKind.FILLS);

    assertThat(service.upload(ME, List.of(files.orders())).files())
        .containsExactly(HistoryFileKind.FILLS, HistoryFileKind.ORDERS);
    assertThat(service.report(UUID.randomUUID())).isEmpty();

    service.delete(ME);
    assertThat(service.report(ME)).isEmpty();
  }

  @Test
  void refusesWhatItCannotUseAndKeepsWhatIsThere() {
    service.upload(ME, List.of(files.fills()));

    refused("Name,Amount\nx,1", "not a history file from Delta");
    refused(files.fills().replace("2026-01-05 10:05:00", "05/01/26 10:05"), "line 2");
    refused(files.fills().replace(",sell,", ",?,"), "could not be read");
    refused(" ", "empty");
    assertThatThrownBy(() -> service.upload(ME, List.of(files.fills(), files.fills())))
        .hasMessageContaining("Fill History twice");
    assertThatThrownBy(() -> service.upload(ME, List.of())).hasMessageContaining("one to three");
    assertThat(service.report(ME).orElseThrow().totals().trades()).isEqualTo(1);
  }

  @Test
  void needsFillHistoryWithAFinishedTrade() {
    refused(files.orders(), "Fill History is missing");
    refused(
        new HistoryFiles().fill("2026-01-05 10:00:00", "buy", 1, "50000").fills(),
        "no finished futures trade");
    assertThat(store.saved).isEmpty();
  }

  private void refused(String content, String message) {
    assertThatThrownBy(() -> service.upload(ME, List.of(content)))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining(message);
  }

  /** In-memory store. */
  private static final class Store implements OwnTradeFileRepository {
    private final Map<UUID, Map<HistoryFileKind, String>> saved = new HashMap<>();

    @Override
    public Map<HistoryFileKind, String> find(UUID userId) {
      return saved.getOrDefault(userId, Map.of());
    }

    @Override
    public void save(UUID userId, Map<HistoryFileKind, String> files, Instant at) {
      saved.computeIfAbsent(userId, u -> new EnumMap<>(HistoryFileKind.class)).putAll(files);
    }

    @Override
    public void delete(UUID userId) {
      saved.remove(userId);
    }
  }
}
