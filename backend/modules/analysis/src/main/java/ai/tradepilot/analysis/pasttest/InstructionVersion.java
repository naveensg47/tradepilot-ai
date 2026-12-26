package ai.tradepilot.analysis.pasttest;

/**
 * One version of the instructions the AI can be tested with (ADR-0137).
 *
 * @param tag fixed id stored with each answer; new wording gets a new tag, so scores of different
 *     wordings are never mixed
 * @param name short name for the screen
 * @param summary one plain sentence on what is different about it
 * @param live {@code true} for the instructions the autopilot trades with
 */
public record InstructionVersion(String tag, String name, String summary, boolean live) {}
