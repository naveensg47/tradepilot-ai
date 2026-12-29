# ADR-0132: Trading moods: Calm, Balanced or Bold in one tap

**Status:** Accepted (2026-12-24; idea of the day, accepted by Naveen)

## Context
How careful the autopilot is depends on several limits in Settings › Discipline. Changing the feel of
trading means editing five or six numbers that only make sense together. One of them also misleads:
with a risk limit of 30%, a trade still risks at most 3%, because that is what a signal asks for
(ADR-0127).

## Decision
1. **Three moods** (`risk/discipline/TradingMood`), each a fixed set of limits:

   | Limit | Calm | Balanced | Bold |
   | --- | --- | --- | --- |
   | Risk per trade (A+ setup / weaker setup) | 1% / 0.5% | 2% / 1% | 3% / 1.5% |
   | Trades per day | 3 | 6 | 10 |
   | Minimum signal score | 75 | 60 | 50 |
   | A good day starts at | 2% up | 3% up | 5% up |
   | After a good day | stop for the day | half size | half size |
   | Recovery mode after a fall of | 3% | 5% | 10% |

2. **Preview first.** Tapping a mood shows each limit's value now, its new value and when it starts.
   Nothing is saved until "Use Calm" is pressed. Nobody is put in a mood by the update.
3. **The risk shown is what a trade really risks**: the lower of the limit and what signals ask for,
   and the weaker setups' share. When only the limit changes, the preview says so.
4. **Same rules as by hand.** Picking a mood goes through `DisciplineSettingsService`: stricter now,
   looser at midnight (ADR-0014). A mood is not a way around that.
5. **Nothing new is stored.** The current mood is worked out by comparing the limits. Editing one by
   hand makes it "Your own mix", and every limit keeps its range up to 50 (ADR-0038).
6. **Other limits are untouched**: daily loss, open trades, leverage, breaks, news pauses, sleep mode,
   holidays and weekends.

API: `GET` and `PUT /api/v1/discipline/mood`. No migration.

## Alternatives considered
- **Store the chosen mood in the profile.** It could disagree with the limits after a manual change.
- **Bold above 3%.** The number would be higher but no trade would get bigger, since signals ask for
  3%. Raising that is a separate decision.
- **Apply on the first tap.** Faster, but a stray tap could change how real money is traded.
- **Let moods switch sleep mode, holidays and weekends too.** Those are about the trader's own hours
  and the calendar, and they apply at once, which would bypass "loosen tomorrow".
- **Use the A+ grade as the minimum.** The grade only sets size (ADR-0064). The minimum score is the
  limit that already decides whether a signal is good enough.

## Consequences
- From a high limit such as 30%, Bold leaves the size of a single trade the same but lowers the limit
  to 3%. The shared Bitcoin and gold cap (ADR-0062) is based on that limit, so it starts to work.
- Because looser parts wait, a mood can be partly in force for the rest of the day; the page says
  "in full from midnight".
- The mood numbers are judgement, not a backtest result. They are one table in one file to change.
