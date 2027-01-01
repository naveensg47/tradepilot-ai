package ai.tradepilot.backtest.pastday;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * The AI's part of a past day: what it would cost, or what it did (ADR-0200).
 *
 * @param unavailable why the AI cannot trade this day, or {@code null}
 * @param model the model that answers
 * @param choices how often it can be asked
 * @param freeTodayUsd AI money left today beside live trading
 * @param run the newest run, or {@code null}
 * @param reads what it said, oldest first
 * @param result what became of it, or {@code null} before the answers are in
 */
public record PastDayAiView(
    String unavailable,
    String model,
    List<Choice> choices,
    BigDecimal freeTodayUsd,
    Run run,
    List<Read> reads,
    DayResult result) {

  /**
   * One choice of how often the AI is asked.
   *
   * @param everyMinutes minutes between two questions
   * @param questions how many questions that makes
   * @param expectedUsd what it will probably cost
   * @param mostUsd the most it can cost
   */
  public record Choice(
      int everyMinutes, int questions, BigDecimal expectedUsd, BigDecimal mostUsd) {}

  /**
   * Where a run stands.
   *
   * @param status see {@link PastDayRun.Status}
   * @param everyMinutes minutes between two questions
   * @param questions how many questions
   * @param expectedUsd cost shown before the start
   * @param costUsd real cost, or {@code null}
   * @param sentAt when it was sent, or {@code null}
   * @param note what it waits for or ended with, or {@code null}
   */
  public record Run(
      PastDayRun.Status status,
      int everyMinutes,
      int questions,
      BigDecimal expectedUsd,
      BigDecimal costUsd,
      Instant sentAt,
      String note) {}

  /**
   * What the AI said at one moment.
   *
   * @param at the moment
   * @param action {@code BUY}, {@code SELL}, {@code WAIT} for waiting trades only, {@code NONE}, or
   *     {@code FAILED} without a usable answer
   * @param words its summary in plain words
   * @param waiting prices it wanted to trade at later
   */
  public record Read(Instant at, String action, String words, List<Waiting> waiting) {}

  /**
   * A price the AI waited for.
   *
   * @param side {@code BUY} or {@code SELL}
   * @param price the price
   */
  public record Waiting(String side, double price) {}
}
