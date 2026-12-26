# Learning note: naming things without storing the name (ADR-0139)

## The problem in one line
Ten different breakouts were all called "Breakout".

## Concepts
- **Hash.** A function that turns any text into a number that looks random but is always the same for
  the same text. The name is that number, used to pick two words.
- **Birthday problem.** Names clash sooner than you expect: with 7,680 names, about 100 strategies
  are enough for an even chance that some two share one.
- **Stable contract.** The word lists look like data, but changing them renames everything. A test
  with three pinned names guards that.

## Patterns used
- **Pure function**: `StrategyNickname.of` needs no database, so any module can call it.
- **Name at the edge**: the API adds the names when it answers; the stored search stays as it was.
- **One list for two shapes**: `foundFor` turns single strategies and playbooks into one
  `FoundStrategy`, so the page has one row component.

## How to explore
1. Strategies page: open Swing, open a strategy, then "All the numbers".
2. API: `GET /api/v1/strategy-searches/{id}`, field `names`.
3. Tests: `StrategyNicknameTest` and `strategySlots.test.ts`.
