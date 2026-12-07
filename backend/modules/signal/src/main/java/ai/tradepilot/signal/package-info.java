/**
 * Signal: the decision stage of the autopilot pipeline (HLD "Autopilot decision pipeline").
 *
 * <ul>
 *   <li>{@code levels}: entry, stop-loss and targets computed by code from ATR and swing levels.
 *   <li>{@code decision}: the {@code Decision} record (taken or skipped, always with the reason),
 *       the rules that turn an AI verdict into a signal, and their storage.
 *   <li>{@code pipeline}: runs once per instrument per candle close and records the outcome.
 * </ul>
 */
package ai.tradepilot.signal;
