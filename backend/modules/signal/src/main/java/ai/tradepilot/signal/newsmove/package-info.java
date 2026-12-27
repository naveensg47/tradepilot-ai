/**
 * Trades gold on the first move after the biggest US news (ADR-0168): a fixed rule, without the AI,
 * that looks at the price 5 seconds after a Fed, inflation or jobs release and goes with it. It
 * runs on the testnet only and parks itself after losing too much.
 */
package ai.tradepilot.signal.newsmove;
