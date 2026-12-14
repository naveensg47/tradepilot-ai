package ai.tradepilot.journal.performance;

/**
 * How the safety rules behaved in the period. The point is not that rules fired (that is them
 * working) but that no trade ever went past one, and the exchange never disagreed with the app.
 *
 * @param blockedByRules autopilot ideas the pre-trade check refused (score, break after losses,
 *     news, daily limit...)
 * @param tradesPastARule trades that were placed although their pre-trade check said no; must be 0
 * @param safetyStops times the account was stopped (kill switch, daily loss limit, break after
 *     losses); news blackouts and weekend pauses are not counted
 * @param mismatches times the exchange showed something the app did not expect (reconciliation)
 */
public record DisciplineRecord(
    int blockedByRules, int tradesPastARule, int safetyStops, int mismatches) {}
