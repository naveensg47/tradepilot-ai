/**
 * Analysis of the trader's own past trades from the files Delta exports (ADR-0160). {@link
 * ai.tradepilot.journal.owntrades.DeltaHistoryParser} reads the files, {@link
 * ai.tradepilot.journal.owntrades.TradeRebuilder} turns fills into whole trades, and {@link
 * ai.tradepilot.journal.owntrades.HabitFinder} and {@link
 * ai.tradepilot.journal.owntrades.OwnTradesAnalyser} say what they show. All four are pure
 * functions without AI. These trades never mix with the autopilot's: nothing outside this package
 * reads them.
 */
package ai.tradepilot.journal.owntrades;
