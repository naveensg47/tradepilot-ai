/**
 * Entry filters (ADR-0033): extra "not now" rules for fast styles, checked by code before any AI
 * call.
 *
 * <ul>
 *   <li><b>Big picture</b>: a scalp is taken only in the direction the 1 hour and 4 hour trends
 *       agree on ({@link ai.tradepilot.signal.filter.BigPictureReader}).
 *   <li><b>Busy hours</b>: scalps only while London or New York is open, when moves are big enough
 *       to beat the fees ({@link ai.tradepilot.signal.filter.BusyHours}).
 * </ul>
 *
 * <p>{@link ai.tradepilot.signal.filter.EntryFilters} is the one entry point the decision pipeline
 * and "Analyse now" use (Facade pattern). Both filters are configurable per style and can be
 * switched off.
 */
package ai.tradepilot.signal.filter;
