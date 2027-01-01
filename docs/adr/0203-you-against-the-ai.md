# ADR-0203: You against the AI on a hidden past day

**Status:** Accepted (2027-01-01; an idea of Claude's, built under Naveen's standing go-ahead for new ideas).

## Context
ADR-0200 lets the strategies and the AI trade a past day. Watching that says little about whether they read the
market better than the trader does. Comparing is only fair when nobody knows the day and all trade it alike.

## Decision
1. **The server picks a random day** of the chosen market that the user has not finished yet, and checks that its
   prices load. The screen shows no date, and the chart uses a neutral one, until the day is over.
2. **Same desk for everyone.** The user's orders run through the same code, costs and sizes as the AI's plans
   (`DayReplayer.orders`): one lot on an index, $100 at risk on Bitcoin and gold. An order goes in a moment later.
3. **The user can close by hand.** That is what people do, so leaving it out would measure something else.
4. **The others' trades stay hidden until the end**, or they would give hints.
5. **The browser holds the running game.** Each order sends the whole list and gets all trades back, as in ADR-0200.
   Only a finished game is stored (`past_day_game`, V90), and only the first result of a day counts.
6. **The AI joins only after the user's tap on its price**, as in ADR-0200. It may answer after the game; its result is
   added then.
7. **The record says how little it means**: below 20 days it is called mostly luck.

## Alternatives considered
- **Keep the running game on the server.** It would survive a reload, but needs a clock, state and clean-up per
  player. Losing an unfinished practice day costs nothing.
- **Send prices minute by minute so the browser cannot know the future.** Safer against cheating, but the only person
  to cheat is the user, and a request per minute makes fast playback stutter.
- **Scale the prices so the level does not give the day away.** Then stops in points would mean nothing.

## Consequences
- A user who knows the last weeks by heart can recognise a day by its price level.
- A reload drops a running game.
- Strategies may hold several trades at once; the user has one per kind. Results are money, not skill alone.
- Five weekday holidays of late 2026 were missing. They were offered as days, and the day after each one had no
  "yesterday", so the strategies hardly traded it. They are in the holiday list now.
