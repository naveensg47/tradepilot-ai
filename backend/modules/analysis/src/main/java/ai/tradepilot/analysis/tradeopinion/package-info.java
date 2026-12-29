/**
 * The AI's opinion on a trade a fixed rule took (ADR-0175): a port through which the AI says
 * whether it likes the trade and why. The signal module gathers the facts and stores the opinion;
 * the Claude adapter lives in {@code judge.claude}. Nothing here can stop or change a trade.
 */
package ai.tradepilot.analysis.tradeopinion;
