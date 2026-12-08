package ai.tradepilot.risk.discipline;

/**
 * One reason the gate refused a trade.
 *
 * @param code machine-readable reason
 * @param message plain-language explanation for the user
 */
public record Veto(VetoCode code, String message) {}
