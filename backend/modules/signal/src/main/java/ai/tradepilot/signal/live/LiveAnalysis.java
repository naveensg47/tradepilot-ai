package ai.tradepilot.signal.live;

import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.signal.basis.StrategyName;
import ai.tradepilot.signal.filter.BigPicture;
import ai.tradepilot.signal.levels.TradeLevels;
import ai.tradepilot.signal.priceaction.PriceActionSnapshot;
import java.time.Instant;

/**
 * The result of "Analyse now" for one instrument.
 *
 * @param symbol instrument symbol
 * @param style the instrument's trading style
 * @param timeframe the style's candle size
 * @param candleOpenTime open time of the newest closed candle analysed
 * @param analysedAt when the analysis ran
 * @param regime market label from code
 * @param regimeReason why
 * @param verdict {@code TRADE} (the autopilot would take it now), {@code WATCH} (a plan exists but
 *     a rule or the AI holds it back) or {@code STAY_OUT}
 * @param reason one plain line on the verdict
 * @param setupType the pattern behind the plan, or {@code null}
 * @param setupReason what code saw, or {@code null}
 * @param direction {@code LONG} or {@code SHORT} when there is a plan, else {@code null}
 * @param levels entry, stop and targets to draw (red stop zone, green target zone), or {@code null}
 * @param ai the AI's verdict, or {@code null} when it was not available
 * @param aiUnavailable why the AI gave no verdict, or {@code null}
 * @param bigPicture the 1 hour and 4 hour trends for the "Big picture" badge (ADR-0033), or {@code
 *     null}
 * @param priceAction the price action read (ADR-0035): structure, last candle, key levels and the
 *     setup, or {@code null} when switched off
 * @param strategy the strategy behind the plan in plain words (ADR-0129), or {@code null} when
 *     there is no plan
 */
public record LiveAnalysis(
    String symbol,
    String style,
    String timeframe,
    Instant candleOpenTime,
    Instant analysedAt,
    String regime,
    String regimeReason,
    String verdict,
    String reason,
    String setupType,
    String setupReason,
    String direction,
    TradeLevels levels,
    SetupJudgement ai,
    String aiUnavailable,
    BigPicture bigPicture,
    PriceActionSnapshot priceAction,
    StrategyName strategy) {}
