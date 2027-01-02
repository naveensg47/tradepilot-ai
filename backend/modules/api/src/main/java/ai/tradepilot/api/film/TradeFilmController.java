package ai.tradepilot.api.film;

import ai.tradepilot.backtest.tradefilm.TradeFilm;
import ai.tradepilot.backtest.tradefilm.TradeFilms;
import java.security.Principal;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * The film of a finished trade (ADR-0206): its candles and what the app thought and did. Read only,
 * no AI call. Requires a signed-in user; an account sees its own trades.
 */
@RestController
@RequestMapping("/api/v1/autopilot/trades")
public class TradeFilmController {

  private final TradeFilms films;

  /**
   * @param films puts the films together
   */
  public TradeFilmController(TradeFilms films) {
    this.films = films;
  }

  /**
   * One film.
   *
   * @param principal signed-in user
   * @param id trade id
   * @return the film
   * @throws ResponseStatusException 404 when it does not exist or belongs to another account, 409
   *     when it never opened or still runs
   */
  @GetMapping("/{id}/film")
  public TradeFilm film(Principal principal, @PathVariable long id) {
    try {
      return films
          .film(UUID.fromString(principal.getName()), id)
          .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such trade"));
    } catch (IllegalStateException e) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, e.getMessage());
    }
  }
}
