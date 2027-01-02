# Learning note: playing a trade back

**The idea in one line:** the screen is a function of one number, the position in the film.

- **Derived frames.** `filmFrame(film, steps, trade, position)` returns everything on the screen. Jumping, playing and
  dragging only change the number, so they can never disagree. It is a pure function, tested without a browser.
- **Look-ahead.** A candle drawn at its opening time already shows where the price will go. Waiting for its end is the same
  rule a backtest needs.
- **Event log as a source.** `trade_event` is append-only. The moved stop is read from its words, so nothing had to be stored
  twice. The price is a pattern that must follow the backend's sentence; a field of its own would be safer.
- **One question over many tables.** `UNION ALL` brings six tables into one shape: when, what, code, words.
- **Ports again.** The Delta film and the index film share only the shape of their answer, and one player shows both.

**Explore:** `TradeFilms`, `lib/tradeFilm.ts`, `TradeFilmPlayer`.
**Try it:** make the film rest longer on the AI's thoughts than on the trade's steps.
Decision: [ADR-0206](../adr/0206-trade-film.md).
