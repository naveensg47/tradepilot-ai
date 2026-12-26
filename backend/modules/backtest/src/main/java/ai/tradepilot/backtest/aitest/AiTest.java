package ai.tradepilot.backtest.aitest;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * A test of the AI on past markets (ADR-0137). Table {@code ai_test}: why: the user starts a test
 * that takes hours to days; this row keeps what was asked, what it may cost and where it stands, so
 * a restart carries on and past tests stay readable.
 *
 * @param id database id
 * @param userId who started it
 * @param status where it stands
 * @param request what is tested
 * @param model the model that answers
 * @param note what it is doing or waiting for, in plain words
 * @param estimatedUsd expected cost, as shown before the start
 * @param maxUsd the most it may cost
 * @param spentUsd what it cost so far, open groups at the most they can cost
 * @param questions all questions
 * @param answered questions with a scored answer
 * @param failed questions without a usable answer
 * @param startedAt when it was started
 * @param finishedAt when it ended, or {@code null}
 */
public record AiTest(
    long id,
    UUID userId,
    AiTestStatus status,
    AiTestRequest request,
    String model,
    String note,
    BigDecimal estimatedUsd,
    BigDecimal maxUsd,
    BigDecimal spentUsd,
    int questions,
    int answered,
    int failed,
    Instant startedAt,
    Instant finishedAt) {}
