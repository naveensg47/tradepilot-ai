# Learning note: a record you cannot flatter

**The idea in one line:** write the prediction down before the market opens, and never touch it again.

- **Store first, judge later.** `IndexAdvisor` saves a suggestion the evening before it starts. Working it
  out afterwards from past prices would give the same rows today, but a changed rule or a corrected
  price would silently rewrite the past.
- **Keep the module apart.** `indexes/build.gradle.kts` lists no trading module. That is a stronger promise
  than a comment: code that tries to place an order does not compile.
- **Pure rule, thin shell.** `IndexRule` and `IndexSuggestion.after` take prices and return values. All
  reading, storing and telling is in `IndexAdvisor`, so the rule is tested without a database.
- **A port for a supplier you may change.** `IndexPrices` hides the free feed. Kite can replace it.
- **Be pessimistic when the data is silent.** A day's high and low do not say which came first, so the
  stop counts when both were reached.

**Explore:** `IndexRule`, `IndexSuggestion`, `IndexAdvisor`, then `IndexesPage.tsx`. Decision:
[ADR-0195](../adr/0195-nifty-and-sensex-suggestions-on-paper.md).
