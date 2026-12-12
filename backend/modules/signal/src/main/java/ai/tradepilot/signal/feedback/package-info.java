/**
 * Trader feedback on AI calls (ADR-0046): a thumbs up or down and a short note on any market read.
 * The notes reach the AI at its next reads on that instrument and the nightly review, so the
 * trader's judgement feeds the daily learning loop.
 */
package ai.tradepilot.signal.feedback;
