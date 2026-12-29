package ai.tradepilot.signal.reentry;

import java.time.Instant;
import java.util.List;

/** Port: recent trades that ended at their original stop and may still be re-entered (ADR-0060). */
public interface StopOuts {

  /**
   * Trades of one instrument stopped out since a moment, that have no re-entry yet and were not
   * themselves a re-entry. Only trades of the Delta account in use: a testnet stop-out never leads
   * to a real-money trade after a switch (ADR-0153).
   *
   * @param symbol instrument
   * @param since earliest close time
   * @return the stop-outs, oldest first
   */
  List<StopOut> since(String symbol, Instant since);
}
