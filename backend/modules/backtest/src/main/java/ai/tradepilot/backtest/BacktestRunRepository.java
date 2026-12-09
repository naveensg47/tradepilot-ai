package ai.tradepilot.backtest;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Stores finished backtests (ADR-0027). */
public interface BacktestRunRepository {

  /**
   * Saves a finished run.
   *
   * @param run the run, without id
   * @return the run with its id
   */
  BacktestRun save(BacktestRun run);

  /**
   * One run with its trades and curve.
   *
   * @param userId owner
   * @param id run id
   * @return the run, or empty when it does not exist or belongs to someone else
   */
  Optional<BacktestRun> find(UUID userId, long id);

  /**
   * The newest runs, summaries only ({@link BacktestRun#result()} is {@code null}).
   *
   * @param userId owner
   * @param limit maximum rows
   * @return runs, newest first
   */
  List<BacktestRun> recent(UUID userId, int limit);

  /**
   * Deletes all but the newest runs.
   *
   * @param userId owner
   * @param keep runs to keep
   * @return rows deleted
   */
  int prune(UUID userId, int keep);
}
