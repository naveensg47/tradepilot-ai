# Learning note: a heads-up near a waiting trade (ADR-0152)

## Concepts
- **Alert fatigue.** Each message makes the next one easier to ignore. Count the messages on past data
  before choosing the limits: the same rule gave 191 without them and 63 with them.
- **Rate limiting with a sliding window.** Keep the times of the last messages, drop those older than 24
  hours, count the rest. Unlike a counter reset at midnight it cannot send two full loads around midnight.
- **Paired comparison.** To test "two halves" we did not compare two sets of trades. Every trade was
  walked twice, with and without the change, and only the difference was averaged.
- **Trying many versions finds lucky ones.** Of 5,760 squeeze versions hundreds looked good on older
  months. The months kept aside show how many were luck: nearly all.

## Patterns used
- **Observer**: the signal module publishes an event and does not know Telegram exists.
- **Separate watcher**: firing a trade and talking about it live in different classes, so a fault in the
  message can never delay an entry.
- **Cheap check first**: the price test runs on every tick, the limit only when something is near.

## How to explore
1. `ReadyTradeNearWatcherTest` shows each limit with small numbers.
2. Settings › Alerts: switch "Price near a waiting trade" off and on.
3. Watch the log for `is near waiting trade` and `Heads-up`.
