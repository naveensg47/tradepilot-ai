/**
 * Port for testing the AI's market read on past moments (ADR-0137): the questions, the answers and
 * the versions of the instructions that can be compared. The Claude adapter is in {@code
 * judge.claude}; choosing moments, scoring and storing are in the backtest module. Nothing here can
 * place an order or change the instructions used for live trading.
 */
package ai.tradepilot.analysis.pasttest;
