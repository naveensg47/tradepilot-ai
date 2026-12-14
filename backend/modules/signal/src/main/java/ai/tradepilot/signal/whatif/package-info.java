/**
 * The weekly "what if" report (ADR-0020 section 5, ADR-0058): the AI's finished calls replayed
 * under other rules (every call, only what was traded, high conviction only, per instrument, side
 * and session, exits all at Target 1 or Target 2) so the trader and the nightly review can see
 * which rules would have earned more. Findings are proposals; nothing changes by itself.
 */
package ai.tradepilot.signal.whatif;
