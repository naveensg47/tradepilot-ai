package ai.tradepilot.signal.style;

import ai.tradepilot.common.domain.TradingStyle;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/** Stores each instrument's chosen trading style (table {@code trading_style}). */
public interface TradingStyleRepository {

  /**
   * Reads every stored choice.
   *
   * @return choices by symbol; instruments nobody has chosen for are absent
   */
  Map<String, StyleChoice> findAll();

  /**
   * Stores or replaces one instrument's choice.
   *
   * @param symbol instrument symbol
   * @param style chosen style
   * @param changedBy who chose it
   * @param at when
   */
  void save(String symbol, TradingStyle style, UUID changedBy, Instant at);
}
