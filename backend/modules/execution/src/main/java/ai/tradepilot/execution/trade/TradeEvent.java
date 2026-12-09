package ai.tradepilot.execution.trade;

import java.time.Instant;

/**
 * One step in the life of a real trade.
 *
 * <p><b>Table {@code trade_event}</b> (Flyway V11). Why it exists: an append-only audit log of
 * every step of every real trade (sent, accepted, rejected, filled, expired, closed, mismatch
 * found), so any trade can be explained afterwards and the go-live gate can prove what the
 * autopilot did and when.
 *
 * @param id database id, {@code null} before it is saved
 * @param tradeId the trade
 * @param type kind of step
 * @param detail what happened, in plain words
 * @param at when
 */
public record TradeEvent(Long id, long tradeId, TradeEventType type, String detail, Instant at) {}
