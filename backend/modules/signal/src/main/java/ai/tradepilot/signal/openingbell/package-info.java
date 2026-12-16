/**
 * Opening-bell setup (ADR-0070): the first minutes after the London and New York opens. Code marks
 * each open's opening range on 5 minute candles, spots a clean breakout or a fake-out back inside,
 * and asks the AI to read the market at that very close with the range and a suggested plan.
 */
package ai.tradepilot.signal.openingbell;
