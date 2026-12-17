package ai.tradepilot.backtest.dayreplay;

import java.math.BigDecimal;
import java.time.Instant;
import tools.jackson.databind.annotation.JsonSerialize;

/**
 * One of the account's trades on the replayed day (table {@code trade}).
 *
 * <p>Prices and money go out as plain decimal strings ({@link PlainDecimalSerializer}, IR-09), the
 * same contract as the trades list and as {@code ReplayTrade} in the frontend.
 *
 * @param id trade id
 * @param direction {@code LONG} or {@code SHORT}
 * @param status where it ended ({@code CLOSED}, {@code EXPIRED} and so on)
 * @param plannedEntry entry limit price
 * @param entryPrice average entry fill, or {@code null} when it never filled
 * @param stopPrice stop-loss placed with the entry
 * @param exitPrice average exit, or {@code null} while open
 * @param pnl result after fees, or {@code null} while open
 * @param exitReason what closed it, or {@code null}
 * @param createdAt when the order was sent
 * @param openedAt when the entry filled, or {@code null}
 * @param closedAt when it closed or the entry was given up, or {@code null}
 * @param planId the trade-map plan it came from, or {@code null} for a trade from a 15-minute read
 */
public record DayTrade(
    long id,
    String direction,
    String status,
    @JsonSerialize(using = PlainDecimalSerializer.class) BigDecimal plannedEntry,
    @JsonSerialize(using = PlainDecimalSerializer.class) BigDecimal entryPrice,
    @JsonSerialize(using = PlainDecimalSerializer.class) BigDecimal stopPrice,
    @JsonSerialize(using = PlainDecimalSerializer.class) BigDecimal exitPrice,
    @JsonSerialize(using = PlainDecimalSerializer.class) BigDecimal pnl,
    String exitReason,
    Instant createdAt,
    Instant openedAt,
    Instant closedAt,
    Long planId) {}
