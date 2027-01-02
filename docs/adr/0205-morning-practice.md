# ADR-0205: Morning practice, one hidden day every day

**Status:** Accepted (2027-01-02; an idea of Claude's, after Naveen asked for ideas that stand out).

## Context
"You against the AI" (ADR-0203) says itself that fewer than 20 days are mostly luck. Nobody plays 20 days in one go.
A short round every morning gets there, and trains reading a chart before the market opens.

## Decision
1. **One round per account and day in India.** The app picks the hidden day; the account's markets take turns. It stays the
   same until the next day, so a reload does not offer a nicer one (`practice_round`, V91).
2. **Picked when the user starts**, not by a nightly job. Nothing runs for someone who does not practise.
3. **Same board, desk and record as ADR-0203.** The result is the ordinary game of that day. An index day runs at 60x and a
   Delta day, which lasts 24 hours, at 300x, so a round with pauses takes about ten minutes.
4. **Three stars:** finished, made money, beat the strategies. The last two need a trade, or ending the day at once would
   earn them.
5. **A row of days on Home.** A weekend without practice does not end it, and today counts only once it is played.
6. **No AI by itself.** The AI joins a round only when the user accepts its price on the board, as before.

## Alternatives considered
- **A score in points or money.** It rewards big risks. Stars ask the two questions that matter.
- **One round over all accounts.** Each broker is a workspace of its own (ADR-0196), so each has its own row.
- **A reminder on the phone.** Easy to add later; one more message every day is easy to hate.

## Consequences
- A round started and left can be started again on the same day, knowing what comes. Only the user would be fooled.
- A day that was started but never finished is not offered again as a hidden day.
- When every day of an account has been played there is no round until the next trading day adds one.
