/**
 * Feed health: the latency watchdog that pauses new entries when live prices lag the exchange by
 * more than a second (ADR-0020). The discipline layer reads it before every entry.
 */
package ai.tradepilot.marketdata.health;
