package ai.tradepilot.journal.execution;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

/**
 * One order the autopilot sent, or tried to send, as the execution report needs it.
 *
 * @param id trade id
 * @param symbol instrument
 * @param direction {@code LONG} or {@code SHORT}
 * @param status the trade's status ({@code REJECTED}, {@code OPEN}, {@code CLOSED} and so on)
 * @param fromReadyTrade {@code true} when a ready trade from the AI's trade map fired it, {@code
 *     false} when a read entered at once
 * @param decidedAt when the signal was made (the trigger time for a ready trade)
 * @param createdAt when the order was saved and sent
 * @param openedAt when the entry was seen filled, or {@code null}
 * @param plannedEntry the entry price the order asked for (after the testnet price alignment)
 * @param entryPrice the average fill price, or {@code null}
 * @param stopPrice the stop sent with the order
 * @param filledContracts contracts filled
 * @param fees fees paid, or {@code null} before the trade closed
 * @param riskAmount money at risk when sized, or {@code null}
 * @param note why it was rejected or closed, or {@code null}
 */
public record ExecutionTrade(
    long id,
    String symbol,
    String direction,
    String status,
    boolean fromReadyTrade,
    Instant decidedAt,
    Instant createdAt,
    Instant openedAt,
    BigDecimal plannedEntry,
    BigDecimal entryPrice,
    BigDecimal stopPrice,
    long filledContracts,
    BigDecimal fees,
    BigDecimal riskAmount,
    String note) {

  /** Rejects missing required values. */
  public ExecutionTrade {
    Objects.requireNonNull(symbol, "symbol");
    Objects.requireNonNull(direction, "direction");
    Objects.requireNonNull(status, "status");
    Objects.requireNonNull(createdAt, "createdAt");
    Objects.requireNonNull(plannedEntry, "plannedEntry");
    Objects.requireNonNull(stopPrice, "stopPrice");
  }

  /** {@code true} once any part of the entry filled. */
  public boolean filled() {
    return openedAt != null && entryPrice != null && filledContracts > 0;
  }

  /** {@code 1} for a long, {@code -1} for a short. */
  int sign() {
    return "SHORT".equals(direction) ? -1 : 1;
  }
}
