/**
 * The sideways trial (ADR-0146): a fixed rule, without the AI, that trades back into the range when
 * a market moves sideways. It runs on the testnet with the smallest order and parks itself after
 * losing too much, because on past prices it only about broke even.
 */
package ai.tradepilot.signal.rangetrial;
