/**
 * Shared strategy contracts (Phase 3c, ADR-0030): setup families and the strategies a trader
 * adopted from a strategy search, readable by the live signal pipeline without a dependency on the
 * backtest module. Regime playbooks (ADR-0032) are sets of adopted strategies, one per kind of
 * market.
 */
package ai.tradepilot.common.strategy;
