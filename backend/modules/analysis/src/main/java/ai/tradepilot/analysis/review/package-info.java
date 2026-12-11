/**
 * The nightly review (ADR-0042): a port through which the AI turns yesterday's calls and results
 * into a few lessons for today's reads and a short morning report. The signal module gathers the
 * facts and stores the review; the Claude adapter lives in {@code judge.claude}.
 */
package ai.tradepilot.analysis.review;
