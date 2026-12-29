/**
 * The second look before entering (ADR-0134): when the price reaches a waiting trade, the AI checks
 * within seconds whether the reason for the trade is still there. Every look is stored and followed
 * to its first target or its stop, skipped trades too, so the app can show whether skipping helped.
 */
package ai.tradepilot.signal.secondlook;
