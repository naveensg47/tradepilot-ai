package ai.tradepilot.backtest.aitest;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Questions sent to the AI together (ADR-0137). Table {@code ai_test_batch}: why: the answers come
 * later, so the app must remember what it sent and count its cost in the daily AI cap from the
 * moment before sending.
 *
 * @param id database id
 * @param testId the test
 * @param providerId the AI service's id; {@code null} when sending did not finish
 * @param sentAt when it was sent
 * @param reservedUsd the most it can cost
 */
public record AiTestGroup(
    long id, long testId, String providerId, Instant sentAt, BigDecimal reservedUsd) {}
