/**
 * Risk: platform and per-user limits, pre-trade checks, daily loss lockout and kill switch. Has the
 * final say on every order.
 *
 * <p>Phase 2a adds {@code sizing} (fixed-fractional position size from the stop distance). The
 * discipline layer and pre-trade checks follow in Phase 2b (ADR-0014).
 */
package ai.tradepilot.risk;
