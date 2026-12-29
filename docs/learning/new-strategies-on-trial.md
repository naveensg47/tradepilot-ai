# Learning note: new strategies start on trial (ADR-0148)

## The problem in one line
A strategy we had never traded placed orders minutes after it was picked.

## Concepts
- **Small samples.** With a 50% win rate, two losses in a row happen one time in four. A rule that reacts
  to two trades mostly reacts to luck. That is why the trial only stops clear trouble.
- **Asymmetric tests.** "Nothing went wrong" and "it works" are different claims. Three days can support
  the first, never the second. Say on screen which one you mean.
- **Derive, do not record.** Practice trades are computed from candles, not collected while the app runs.
  Run the calculation twice and you get the same answer, and a sleeping computer loses nothing.
- **Absence as a default.** Old adoptions have no row in `strategy_trial`, and no row means "trades". No
  existing row had to be changed.

## Patterns used
- **Port with a default method**: `AdoptedStrategies.onTrial` lets the signal module ask one question
  without knowing the research module.
- **Repository**: `StrategyTrialRepository` hides the SQL, so the service is tested without a database.
- **Reuse over copy**: `StrategyReplay.tradesSince` is the health check's replay with a start time.

## How to explore
1. Strategies page: adopt a strategy and look for "On trial, day 1 of 3".
2. API: `GET /api/v1/adopted-strategies/live` (field `trial`) and `POST .../live/{id}/start`.
3. AI Insights: a signal during the trial says it was practice.
4. Tests: `StrategyTrialServiceTest` (rules) and `StrategyTrialIT` (real database).
