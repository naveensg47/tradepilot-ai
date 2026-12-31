package ai.tradepilot.execution.trade;

import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.ExchangeOrder;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * A real trade the autopilot sent to the exchange: one bracket order (entry limit with its
 * stop-loss and take-profit) and what became of it.
 *
 * <p><b>Table {@code trade}</b> (Flyway V11). Why it exists: every bracket order the autopilot
 * sends needs one record of what was planned, what filled, how it ended and what it made or lost
 * after fees. The discipline layer counts these as the account's trades, reconciliation keeps them
 * in line with the exchange, and the Autopilot and Positions pages show them.
 *
 * @param id database id, {@code null} before it is saved
 * @param preTradeCheckId the discipline check that allowed it
 * @param decisionId the decision ({@code analysis_run}) whose signal it trades
 * @param userId account
 * @param symbol instrument
 * @param direction long or short
 * @param status where it stands
 * @param clientOrderId idempotency key sent with the entry
 * @param exchangeOrderId the entry's exchange order id, {@code null} until known
 * @param contracts contracts ordered; 0 when it was rejected before sizing
 * @param filledContracts contracts the entry filled
 * @param contractValue underlying per contract, {@code null} before sizing
 * @param plannedEntry entry limit price from the signal
 * @param stopPrice stop-loss price, on the exchange with the entry
 * @param takeProfitPrice take-profit price, on the exchange with the entry
 * @param entryPrice average entry fill price, {@code null} until filled
 * @param exitPrice average exit fill price, {@code null} until closed
 * @param fees fees paid, {@code null} until closed
 * @param pnl realised profit after fees, {@code null} until closed
 * @param riskPct risk the discipline check allowed, percent of equity
 * @param riskAmount money lost at the stop, before fees; {@code null} before sizing
 * @param equityAtEntry wallet balance the size was computed from
 * @param exitReason what closed it, {@code null} until closed
 * @param note plain-language note, such as why it was rejected
 * @param entryExpiresAt an unfilled entry is cancelled at this time
 * @param createdAt when it was saved
 * @param openedAt when the entry fill was seen
 * @param closedAt when the close was seen
 * @param updatedAt last change
 */
public record ManagedTrade(
    Long id,
    long preTradeCheckId,
    long decisionId,
    UUID userId,
    String symbol,
    Direction direction,
    TradeStatus status,
    String clientOrderId,
    Long exchangeOrderId,
    long contracts,
    long filledContracts,
    BigDecimal contractValue,
    BigDecimal plannedEntry,
    BigDecimal stopPrice,
    BigDecimal takeProfitPrice,
    BigDecimal entryPrice,
    BigDecimal exitPrice,
    BigDecimal fees,
    BigDecimal pnl,
    BigDecimal riskPct,
    BigDecimal riskAmount,
    BigDecimal equityAtEntry,
    ExitReason exitReason,
    String note,
    Instant entryExpiresAt,
    Instant createdAt,
    Instant openedAt,
    Instant closedAt,
    Instant updatedAt) {

  /** Requires the identifying fields and the plan. */
  public ManagedTrade {
    Objects.requireNonNull(userId, "userId");
    Objects.requireNonNull(symbol, "symbol");
    Objects.requireNonNull(direction, "direction");
    Objects.requireNonNull(status, "status");
    Objects.requireNonNull(clientOrderId, "clientOrderId");
    Objects.requireNonNull(plannedEntry, "plannedEntry");
    Objects.requireNonNull(stopPrice, "stopPrice");
    Objects.requireNonNull(takeProfitPrice, "takeProfitPrice");
    Objects.requireNonNull(riskPct, "riskPct");
    Objects.requireNonNull(entryExpiresAt, "entryExpiresAt");
    Objects.requireNonNull(createdAt, "createdAt");
    Objects.requireNonNull(updatedAt, "updatedAt");
  }

  /** Whether this open order is a stop-loss on the side that can close this trade. */
  public boolean matchesStop(ExchangeOrder order) {
    return symbol.equals(order.symbol())
        && order.isStopLoss()
        && order.side() == direction.exitSide();
  }

  /**
   * Returns a copy carrying the database id.
   *
   * @param newId the id
   * @return the copy
   */
  public ManagedTrade withId(long newId) {
    return new ManagedTrade(
        newId,
        preTradeCheckId,
        decisionId,
        userId,
        symbol,
        direction,
        status,
        clientOrderId,
        exchangeOrderId,
        contracts,
        filledContracts,
        contractValue,
        plannedEntry,
        stopPrice,
        takeProfitPrice,
        entryPrice,
        exitPrice,
        fees,
        pnl,
        riskPct,
        riskAmount,
        equityAtEntry,
        exitReason,
        note,
        entryExpiresAt,
        createdAt,
        openedAt,
        closedAt,
        updatedAt);
  }

  /**
   * Returns a copy with the computed size.
   *
   * @param size contracts
   * @param value underlying per contract
   * @param risk money lost at the stop
   * @param equity wallet balance used
   * @param now when
   * @return the copy
   */
  public ManagedTrade sized(
      long size, BigDecimal value, BigDecimal risk, BigDecimal equity, Instant now) {
    return new ManagedTrade(
        id,
        preTradeCheckId,
        decisionId,
        userId,
        symbol,
        direction,
        status,
        clientOrderId,
        exchangeOrderId,
        size,
        filledContracts,
        value,
        plannedEntry,
        stopPrice,
        takeProfitPrice,
        entryPrice,
        exitPrice,
        fees,
        pnl,
        riskPct,
        risk,
        equity,
        exitReason,
        note,
        entryExpiresAt,
        createdAt,
        openedAt,
        closedAt,
        now);
  }

  /**
   * Returns a copy in a new status with a note.
   *
   * @param newStatus the status
   * @param newNote plain-language note, may be {@code null} to keep the old one
   * @param now when
   * @return the copy
   */
  public ManagedTrade withStatus(TradeStatus newStatus, String newNote, Instant now) {
    return new ManagedTrade(
        id,
        preTradeCheckId,
        decisionId,
        userId,
        symbol,
        direction,
        newStatus,
        clientOrderId,
        exchangeOrderId,
        contracts,
        filledContracts,
        contractValue,
        plannedEntry,
        stopPrice,
        takeProfitPrice,
        entryPrice,
        exitPrice,
        fees,
        pnl,
        riskPct,
        riskAmount,
        equityAtEntry,
        exitReason,
        newNote == null ? note : newNote,
        entryExpiresAt,
        createdAt,
        openedAt,
        closedAt,
        now);
  }

  /**
   * Returns a copy carrying the entry's exchange order id.
   *
   * @param orderId exchange order id
   * @param now when
   * @return the copy
   */
  public ManagedTrade withExchangeOrderId(long orderId, Instant now) {
    return new ManagedTrade(
        id,
        preTradeCheckId,
        decisionId,
        userId,
        symbol,
        direction,
        status,
        clientOrderId,
        orderId,
        contracts,
        filledContracts,
        contractValue,
        plannedEntry,
        stopPrice,
        takeProfitPrice,
        entryPrice,
        exitPrice,
        fees,
        pnl,
        riskPct,
        riskAmount,
        equityAtEntry,
        exitReason,
        note,
        entryExpiresAt,
        createdAt,
        openedAt,
        closedAt,
        now);
  }

  /**
   * Returns a copy with the entry filled: the position is open. The note is cleared, since it
   * described the wait for the entry.
   *
   * @param filled contracts filled
   * @param price average fill price
   * @param now when the fill was seen
   * @return the copy
   */
  public ManagedTrade opened(long filled, BigDecimal price, Instant now) {
    return new ManagedTrade(
        id,
        preTradeCheckId,
        decisionId,
        userId,
        symbol,
        direction,
        TradeStatus.OPEN,
        clientOrderId,
        exchangeOrderId,
        contracts,
        filled,
        contractValue,
        plannedEntry,
        stopPrice,
        takeProfitPrice,
        price,
        exitPrice,
        fees,
        pnl,
        riskPct,
        riskAmount,
        equityAtEntry,
        exitReason,
        null,
        entryExpiresAt,
        createdAt,
        now,
        closedAt,
        now);
  }

  /**
   * Returns a copy that records part of the entry as filled while the rest still rests on the book
   * (R05). The status stays {@link TradeStatus#WAITING_FOR_ENTRY}, so the trade is not managed yet,
   * but the exposure is on record for the trades page, the ledger and the panic report.
   *
   * @param filled contracts filled so far
   * @param price average fill price so far
   * @param now when the fill was seen
   * @return the copy
   */
  public ManagedTrade partlyFilled(long filled, BigDecimal price, Instant now) {
    return new ManagedTrade(
        id,
        preTradeCheckId,
        decisionId,
        userId,
        symbol,
        direction,
        status,
        clientOrderId,
        exchangeOrderId,
        contracts,
        filled,
        contractValue,
        plannedEntry,
        stopPrice,
        takeProfitPrice,
        price,
        exitPrice,
        fees,
        pnl,
        riskPct,
        riskAmount,
        equityAtEntry,
        exitReason,
        "Entry partly filled: %d of %d contracts; the rest still waits."
            .formatted(filled, contracts),
        entryExpiresAt,
        createdAt,
        openedAt,
        closedAt,
        now);
  }

  /**
   * Replaces a closed trade's recorded result (ADR-0154). When it closed stays as it was, so the
   * result still counts on its own day.
   *
   * @param price average exit price
   * @param paid fees of entry and exit
   * @param profit result after fees
   * @param reason why it closed
   * @param newNote what the trades page says about the correction
   * @param now time of the correction
   * @return the corrected trade
   */
  public ManagedTrade corrected(
      BigDecimal price,
      BigDecimal paid,
      BigDecimal profit,
      ExitReason reason,
      String newNote,
      Instant now) {
    ManagedTrade c = closed(price, paid, profit, reason, newNote, now);
    return new ManagedTrade(
        c.id,
        c.preTradeCheckId,
        c.decisionId,
        c.userId,
        c.symbol,
        c.direction,
        c.status,
        c.clientOrderId,
        c.exchangeOrderId,
        c.contracts,
        c.filledContracts,
        c.contractValue,
        c.plannedEntry,
        c.stopPrice,
        c.takeProfitPrice,
        c.entryPrice,
        c.exitPrice,
        c.fees,
        c.pnl,
        c.riskPct,
        c.riskAmount,
        c.equityAtEntry,
        c.exitReason,
        c.note,
        c.entryExpiresAt,
        c.createdAt,
        c.openedAt,
        closedAt,
        now);
  }

  /**
   * Returns a copy with the position closed.
   *
   * @param price average exit price
   * @param paid fees paid on entry and exit
   * @param profit realised profit after fees
   * @param reason what closed it
   * @param newNote plain-language note, may be {@code null}
   * @param now when the close was seen
   * @return the copy
   */
  public ManagedTrade closed(
      BigDecimal price,
      BigDecimal paid,
      BigDecimal profit,
      ExitReason reason,
      String newNote,
      Instant now) {
    return new ManagedTrade(
        id,
        preTradeCheckId,
        decisionId,
        userId,
        symbol,
        direction,
        TradeStatus.CLOSED,
        clientOrderId,
        exchangeOrderId,
        contracts,
        filledContracts,
        contractValue,
        plannedEntry,
        stopPrice,
        takeProfitPrice,
        entryPrice,
        price,
        paid,
        profit,
        riskPct,
        riskAmount,
        equityAtEntry,
        reason,
        newNote == null ? note : newNote,
        entryExpiresAt,
        createdAt,
        openedAt,
        now,
        now);
  }
}
