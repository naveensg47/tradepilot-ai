package ai.tradepilot.indexes;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * One trading day of an index.
 *
 * @param day trading day in India
 * @param open first price
 * @param high highest price
 * @param low lowest price
 * @param close last price; still moving while the day is not over
 */
public record DayBar(
    LocalDate day, BigDecimal open, BigDecimal high, BigDecimal low, BigDecimal close) {}
