/**
 * "Ask the AI" on a chart (ADR-0125): gathers what the AI knows and plans for one market, puts the
 * trader's question to it, and keeps the conversation and its cost. Information only: nothing here
 * opens, changes or closes a trade, and no answer reaches the autopilot.
 */
package ai.tradepilot.signal.ask;
