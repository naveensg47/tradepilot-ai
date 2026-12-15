/**
 * Sizing by setup quality (ADR-0064): A+ setups risk the full per-trade risk, weaker ones a share
 * of it. The grade only ever lowers risk and never blocks a trade.
 */
package ai.tradepilot.risk.quality;
