package ai.tradepilot.signal.timeframe;

import ai.tradepilot.common.domain.Timeframe;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/** Stores each instrument's chosen signal candle size (table {@code signal_timeframe}). */
public interface SignalTimeframeRepository {

  /**
   * Returns every stored choice.
   *
   * @return choices by symbol; instruments nobody has chosen for are absent
   */
  Map<String, SignalTimeframeChoice> findAll();

  /**
   * Stores or replaces the choice for one instrument.
   *
   * @param symbol instrument symbol
   * @param timeframe chosen candle size
   * @param changedBy the user who chose it
   * @param at when
   */
  void save(String symbol, Timeframe timeframe, UUID changedBy, Instant at);
}
