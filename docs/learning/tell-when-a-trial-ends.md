# Learning note: telling when a trial ends (ADR-0157)

## Concepts
- **Change feed with a cursor.** The alert code remembers the last row it handled and asks for newer ones.
  It works after any restart, because the memory is in the database and not in the running app.
- **When a cursor is not enough.** It needs rows to appear in the order it reads them. If a row can turn up
  late with an older position, the cursor has already passed it. Then remember each row by itself.
- **Reading a state instead of an event.** "Extended" is stored nowhere. It follows from two facts: the
  trial was checked after its planned end, and it still runs. That avoids a copy of the loss limit.

## Patterns used
- **Port and adapter**: `AlertFeed` says what is needed, `JdbcAlertFeed` holds the SQL, and the tests use a
  list in memory.
- **Idempotent consumer**: handling the same trial twice sends one message.

## How to explore
1. `AlertPollerTest`: ended before the first start, sent once, retried, switched off.
2. `StrategyTrialIT`: a playbook with two parts gives one message.
3. `SELECT * FROM alert_cursor WHERE source LIKE 'TRIALS%';`
