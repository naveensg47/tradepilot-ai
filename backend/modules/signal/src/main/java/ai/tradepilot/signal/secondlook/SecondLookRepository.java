package ai.tradepilot.signal.secondlook;

import java.time.Instant;
import java.util.List;

/** Stores second looks (ADR-0134, table {@code second_look}). */
public interface SecondLookRepository {

  /**
   * Stores a look, at most once per waiting trade.
   *
   * @param look the look, without id
   */
  void save(SecondLook look);

  /**
   * Looks whose result is not known yet, oldest first.
   *
   * @return the looks
   */
  List<SecondLook> findOpen();

  /**
   * Records what the market did, once.
   *
   * @param id the look
   * @param result the result
   */
  void settle(long id, SecondLookScorer.Result result);

  /**
   * Looks taken since a time, newest first.
   *
   * @param since inclusive start
   * @return the looks
   */
  List<SecondLook> findSince(Instant since);
}
