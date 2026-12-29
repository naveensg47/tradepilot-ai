/**
 * The AI's opinion on trades that a fixed rule took without asking it (ADR-0175): adopted
 * strategies, multi-day trades, the sideways trial and the news trade. A job of its own asks after
 * the trade is open, so the opinion can never stop, delay or change one.
 */
package ai.tradepilot.signal.tradeopinion;
