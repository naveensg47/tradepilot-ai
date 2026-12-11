package ai.tradepilot.api.research;

/**
 * Which regime playbook to adopt (ADR-0032).
 *
 * @param searchId the search
 * @param playbookId the playbook's id in it
 */
public record AdoptPlaybookRequest(Long searchId, String playbookId) {}
