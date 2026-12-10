package ai.tradepilot.api.research;

/**
 * Which search result to adopt.
 *
 * @param searchId the search
 * @param candidateId the strategy's id in it
 */
public record AdoptRequest(Long searchId, String candidateId) {}
