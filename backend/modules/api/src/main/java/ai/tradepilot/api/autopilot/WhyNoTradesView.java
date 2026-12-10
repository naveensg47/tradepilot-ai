package ai.tradepilot.api.autopilot;

import ai.tradepilot.signal.decision.DecisionRepository.OutcomeCount;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * The "Why no trades?" report (ADR-0029): where each candle close ended, what blocked the signals
 * that made it through, and the account facts that stop orders. The UI turns the codes into plain
 * words.
 *
 * @param since start of the window
 * @param hours length of the window
 * @param outcomes decisions by instrument and result ({@code SIGNAL} or a skip reason)
 * @param checks this account's pre-trade checks: {@code ALLOWED} or the veto code, with counts
 * @param tradingMode {@code PAPER} or {@code EXCHANGE}
 * @param exchangeBlocker why exchange orders cannot be sent now, or {@code null}
 * @param styles each instrument's trading style
 * @param aiSpentToday AI dollars spent today (UTC)
 * @param aiDollarsPerDay the daily AI cap
 */
public record WhyNoTradesView(
    Instant since,
    int hours,
    List<OutcomeCount> outcomes,
    Map<String, Long> checks,
    String tradingMode,
    String exchangeBlocker,
    Map<String, String> styles,
    BigDecimal aiSpentToday,
    BigDecimal aiDollarsPerDay) {}
