package ai.tradepilot.journal.owntrades;

import ai.tradepilot.risk.discipline.DisciplineSettings;
import java.time.Clock;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Takes in the history files a trader downloaded from Delta and reports on them (ADR-0160). The log
 * only says how many files and trades there were: what is in them is private.
 */
@Service
public class OwnTradesService {

  private static final Logger log = LoggerFactory.getLogger(OwnTradesService.class);

  /** Largest file in characters; 90 days of busy trading is about a tenth of it. */
  static final int MAX_CHARACTERS = 10_000_000;

  private final OwnTradeFileRepository files;
  private final Clock clock;

  /**
   * @param files the uploaded files
   * @param clock time source
   */
  public OwnTradesService(OwnTradeFileRepository files, Clock clock) {
    this.files = files;
    this.clock = clock;
  }

  /**
   * Saves new files and analyses them together with those already here. Nothing is saved unless the
   * whole analysis works.
   *
   * @param userId account id
   * @param contents one to three files, in any order
   * @return the report
   * @throws IllegalArgumentException with words for the trader when a file cannot be used
   */
  public OwnTradesReport upload(UUID userId, List<String> contents) {
    if (contents == null
        || contents.isEmpty()
        || contents.size() > HistoryFileKind.values().length) {
      throw new IllegalArgumentException("Choose one to three files.");
    }
    Map<HistoryFileKind, String> added = new EnumMap<>(HistoryFileKind.class);
    for (String content : contents) {
      if (content == null || content.isBlank()) {
        throw new IllegalArgumentException("One of the files is empty.");
      }
      if (content.length() > MAX_CHARACTERS) {
        throw new IllegalArgumentException(
            "One of the files is too large. Download a shorter period.");
      }
      // PostgreSQL cannot store this character, and no CSV has it.
      if (content.indexOf('\0') >= 0) {
        throw new IllegalArgumentException("One of the files is not a CSV file.");
      }
      HistoryFileKind kind = DeltaHistoryParser.kindOf(content);
      if (added.put(kind, content) != null) {
        throw new IllegalArgumentException("You chose " + kind.title() + " twice.");
      }
    }
    Map<HistoryFileKind, String> all = new EnumMap<>(HistoryFileKind.class);
    all.putAll(files.find(userId));
    all.putAll(added);
    OwnTradesReport report = analyse(all);
    files.save(userId, added, clock.instant());
    log.info(
        "Own trades uploaded for user {}: files={}, trades={}",
        userId,
        added.keySet(),
        report.totals().trades());
    return report;
  }

  /**
   * The report on the files uploaded earlier.
   *
   * @param userId account id
   * @return the report, or empty when there are no files
   */
  public Optional<OwnTradesReport> report(UUID userId) {
    Map<HistoryFileKind, String> stored = files.find(userId);
    return stored.isEmpty() ? Optional.empty() : Optional.of(analyse(stored));
  }

  /**
   * How the uploaded trades would have turned out with the app's limits kept (ADR-0161). Nothing is
   * stored and nothing is changed.
   *
   * @param userId account id
   * @param settings the limits to replay with
   * @return the comparison, or empty when there are no files
   * @throws IllegalArgumentException with words for the trader when a file is missing for it
   */
  public Optional<RulesReplay> withRules(UUID userId, DisciplineSettings settings) {
    Map<HistoryFileKind, String> stored = files.find(userId);
    return stored.isEmpty()
        ? Optional.empty()
        : Optional.of(RulesReplayer.replay(read(stored), settings));
  }

  /**
   * Deletes the files; nothing of them is kept.
   *
   * @param userId account id
   */
  public void delete(UUID userId) {
    files.delete(userId);
    log.info("Own trades deleted for user {}", userId);
  }

  /** Reads and analyses a set of files. */
  private static OwnTradesReport analyse(Map<HistoryFileKind, String> files) {
    return OwnTradesAnalyser.analyse(List.copyOf(files.keySet()), read(files));
  }

  /** Reads a set of files; Fill History must be one of them. */
  private static AccountHistory read(Map<HistoryFileKind, String> files) {
    if (!files.containsKey(HistoryFileKind.FILLS)) {
      throw new IllegalArgumentException(
          "Fill History is missing. Your trades are rebuilt from it, so add that file too.");
    }
    String orders = files.get(HistoryFileKind.ORDERS);
    String assets = files.get(HistoryFileKind.ASSETS);
    return new AccountHistory(
        DeltaHistoryParser.fills(files.get(HistoryFileKind.FILLS)),
        orders == null ? List.of() : DeltaHistoryParser.orders(orders),
        assets == null ? List.of() : DeltaHistoryParser.entries(assets));
  }
}
