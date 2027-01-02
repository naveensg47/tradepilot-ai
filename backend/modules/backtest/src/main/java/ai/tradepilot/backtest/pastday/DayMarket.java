package ai.tradepilot.backtest.pastday;

import java.time.LocalDate;
import java.util.List;

/**
 * A market whose past days can be traded again (ADR-0200).
 *
 * @param key id of the market
 * @param name name for the screen
 * @param account the broker account it belongs to, {@code DELTA} or {@code ZERODHA}
 * @param days days that can be picked, newest first
 */
public record DayMarket(String key, String name, String account, List<LocalDate> days) {}
