/**
 * The trader's own chart levels (ADR-0111): horizontal prices drawn on an instrument's chart. A
 * live-price watcher announces when price reaches one, and the AI's market read lists them as "Your
 * level at X" next to the levels code finds. Only the exchange owner's levels are used, because
 * they steer the AI that trades the owner's key (ADR-0071).
 */
package ai.tradepilot.signal.mylevels;
