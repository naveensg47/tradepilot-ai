package ai.tradepilot.indexes;

import java.util.List;
import java.util.Optional;

/** Stores suggestions, so a result can never change after the fact. */
public interface IndexSuggestionRepository {

  /**
   * Stores a new suggestion unless that market already has one for that day.
   *
   * @param suggestion the suggestion, without an id
   * @return the stored one, or empty when it already existed
   */
  Optional<IndexSuggestion> add(IndexSuggestion suggestion);

  /**
   * Stores the progress of a suggestion.
   *
   * @param suggestion a stored suggestion
   */
  void update(IndexSuggestion suggestion);

  /**
   * The suggestion of a market that has not ended.
   *
   * @param market key of the index
   * @return the suggestion, or empty
   */
  Optional<IndexSuggestion> live(String market);

  /**
   * Every suggestion.
   *
   * @return newest first
   */
  List<IndexSuggestion> all();
}
