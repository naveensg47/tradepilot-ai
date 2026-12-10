/**
 * Code rules that look for a setup before the AI is asked (ADR-0029). Only a candidate that also
 * passes the style's stop and reward rules reaches the AI, which keeps the daily AI spend low and
 * makes the AI confirm one concrete plan. Backtests use the same detector.
 */
package ai.tradepilot.signal.candidate;
