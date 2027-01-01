package ai.tradepilot.backtest.pastday;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * One trade of a replayed day (ADR-0200).
 *
 * @param type {@code SCALP}, {@code INTRADAY} or {@code SWING}
 * @param strategy what it is based on, in plain words
 * @param side {@code BUY} or {@code SELL}
 * @param reason why it was opened
 * @param openedAt when it was opened
 * @param entry price at the start
 * @param stop price that ends it with a loss, or {@code null}
 * @param target price that ends it with a win, or {@code null}
 * @param closedAt when it ended, or {@code null} while it still runs
 * @param exit price at the end, or the last known one
 * @param ended why it ended, {@code OPEN} while it still runs
 * @param money result after costs, in the market's currency
 * @param risk money it could lose
 */
public record DayTrade(
    String type,
    String strategy,
    String side,
    String reason,
    Instant openedAt,
    double entry,
    Double stop,
    Double target,
    Instant closedAt,
    Double exit,
    String ended,
    BigDecimal money,
    BigDecimal risk) {}
