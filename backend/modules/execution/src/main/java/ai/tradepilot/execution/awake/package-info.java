/**
 * Keeps the computer awake while the autopilot may trade, and notices when it slept anyway
 * (ADR-0133). The app runs on the trader's own Mac, so a sleeping Mac is a stopped autopilot.
 */
package ai.tradepilot.execution.awake;
