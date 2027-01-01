# Learning note: tools that any account can plug into

**The idea in one line:** write the tool once against an interface, and let each account bring its own knowledge.

- **Ports and adapters.** `workshop` owns the interface `StrategyAccount`; `indexes` and `backtest` implement it. The
  dependency points at the tool, so the tool never learns what an option is.
- **Spring collects the plugs.** `StrategyAccounts` asks for a `List` of them. A new broker is a new `@Component`, with no
  switch statement to extend.
- **Trying many things makes luck look like skill.** Toss 5,616 coins ten times each and some show ten heads. `LuckTest` asks
  how good the best of that many would look with no skill at all.
- **Two kinds of fair test.** Newer prices held back during the search, and the league, whose prices did not exist when the
  strategy joined. Only the second cannot be spoiled by searching again.
- **Survivorship bias.** Losers leave the table but stay in the count. Dropping them would flatter the rest.
- **Append-only records.** League trades are only added, so new code cannot change an old result.

**Explore:** `StrategyAccount`, then `StrategyFinder`, `StrategyJudge` and `League`, then `ZerodhaStrategies`.
**Try it:** in `LeagueTest`, leave the members that left out of the luck check. What happens to the best one's chance?
Decision: [ADR-0201](../adr/0201-strategy-tools-for-every-account.md).
