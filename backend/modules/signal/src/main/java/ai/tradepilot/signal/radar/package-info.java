/**
 * The multi-timeframe market radar (R15, ADR-0086): reads 1m, 3m and 5m charts of each instrument
 * with the price action reader and lists the setups it sees, once each, with the frames that show
 * them. Information only: it never asks the AI and never places an order.
 */
package ai.tradepilot.signal.radar;
