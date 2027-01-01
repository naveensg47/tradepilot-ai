package ai.tradepilot.indexes;

/**
 * A suggestion was made, started or ended; published after it is stored.
 *
 * @param marketName name of the index shown to the trader
 * @param suggestion the suggestion after the change
 */
public record IndexSuggestionEvent(String marketName, IndexSuggestion suggestion) {}
