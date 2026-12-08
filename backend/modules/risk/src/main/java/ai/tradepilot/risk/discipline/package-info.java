/**
 * The discipline layer (ADR-0014): the account state machine (active, cooldown, blackout, locked
 * for the day, paused, killed), the pre-trade gate every trade passes, "tighten now, loosen
 * tomorrow" settings, and the kill switch. Nothing here can be overridden in the moment.
 */
package ai.tradepilot.risk.discipline;
