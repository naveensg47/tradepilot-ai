package ai.tradepilot.signal.ask;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Storage of the questions asked about charts (Repository pattern, ADR-0125). */
public interface ChartQuestionRepository {

  /**
   * Stores a question.
   *
   * @param question the question, without id
   */
  void save(ChartQuestion question);

  /**
   * The newest answered questions of one trader on one instrument.
   *
   * @param userId the trader
   * @param symbol instrument
   * @param since earliest time asked, inclusive
   * @param limit maximum rows
   * @return answered questions, newest first
   */
  List<ChartQuestion> answered(UUID userId, String symbol, Instant since, int limit);

  /**
   * What questions cost since a moment, whoever asked: they are all paid with the same key.
   *
   * @param since inclusive start
   * @return number and total cost
   */
  Spent spentSince(Instant since);

  /**
   * Cost of a period.
   *
   * @param questions questions billed
   * @param dollars their total cost
   */
  record Spent(long questions, BigDecimal dollars) {}
}
