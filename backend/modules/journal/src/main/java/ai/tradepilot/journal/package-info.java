/**
 * Journal: the trader's record of what the autopilot did and how well (Phase 5).
 *
 * <p>{@code performance}: the performance report (win rate, expectancy, profit factor, maximum
 * drawdown, discipline record) and the go-live readiness check (ADR-0055). Everything is read from
 * the audit tables other modules already write ({@code trade}, {@code trade_event}, {@code
 * pre_trade_check}, {@code discipline_event}); this module writes nothing and changes no trading
 * code.
 */
package ai.tradepilot.journal;
