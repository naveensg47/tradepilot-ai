/**
 * The review of one closed trade (ADR-0135): a port through which the AI says what went right, what
 * went wrong and what it learned. The signal module gathers the facts and stores the review; the
 * Claude adapter lives in {@code judge.claude}.
 */
package ai.tradepilot.analysis.tradereview;
