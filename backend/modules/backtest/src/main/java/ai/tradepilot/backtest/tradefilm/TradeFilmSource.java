package ai.tradepilot.backtest.tradefilm;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Port: what was stored about a trade while it happened (ADR-0206). */
public interface TradeFilmSource {

  /**
   * One trade.
   *
   * @param userId the account; another account's trade is not found
   * @param tradeId trade id
   * @return the trade, or empty
   */
  Optional<FilmedTrade> trade(UUID userId, long tradeId);

  /**
   * The plan, second look, opinion, audit steps and review of a trade.
   *
   * @param trade the trade
   * @return in no particular order
   */
  List<FilmStep> steps(FilmedTrade trade);

  /**
   * The AI's reads of a market.
   *
   * @param symbol instrument
   * @param from start, included
   * @param to end, not included
   * @return oldest first
   */
  List<FilmStep> reads(String symbol, Instant from, Instant to);
}
