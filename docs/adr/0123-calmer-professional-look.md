# ADR-0123: One calmer look, numbers first

**Status:** Accepted (2026-12-22; Naveen: "Do you see any improvements can be made on how UI looks.
Make it more professional platform".)

## Context
The screens had grown card by card, in two hands. Looked at side by side:

1. **Several styles at once.** Two card designs, grey and white card titles, a violet and a cyan
   accent, gradients behind the page, the menu, the numbers and every card.
2. **Prices in a typewriter font.** `font-mono` fell back to Courier or Menlo next to Inter.
3. **Home did not start with the numbers.** Its first block was links and codes such as
   "EXCHANGE · ACTIVE", mostly repeating the top bar and the cards below. On phones the page was
   wider than the screen.
4. **Chart labels covered the newest candles,** the part a trader looks at, and an open trade's
   target could sit outside the chart.
5. **A running trade was a tall stack** of numbers, small print and loose buttons.

## Decision
Frontend only. No rule, order or API changes.

1. **One set of tokens** in `index.css`: neutral dark panels, one hairline border, one accent (the
   cyan classes now resolve to it), no decorative gradients. Colour is kept for meaning: green won,
   red lost, amber needs a look. Every card uses `surface`, every card title `card-title`.
2. **One font.** `font-mono` is Inter with equal-width digits, so columns still line up. A real
   fixed-width font (`font-code`) stays for codes, keys and commands.
3. **Top bar:** live prices with the 24-hour change on every page (wide screens), and an account
   menu instead of the email and a Sign out button. "Stop everything" stays where it was.
4. **Home:** the four numbers first. Above them only what needs a look (autopilot not trading,
   data not confirmed, an unconfirmed order, an idea to check), and nothing when all is well.
5. **The trade line** (`TradeLadder`): stop on the left, last target on the right, entry and targets
   marked, the live price moving on it. The same for buys and sells: right is better. It shows no
   price when the quote is not fresh. The exact prices stay in text beside it.
6. **Chart:** room at the right edge for the names of the lines; the scale includes the trade's
   entry, stop and targets, up to 1.8 times the candles' own range so a far swing target cannot
   flatten them. On phones the lines show prices only, with fewer, wider candles.
7. **Plain words** where codes showed: "Sell · rising market" instead of "SHORT · TRENDING_UP", and
   "22 Dec, 13:01" instead of "12/22/2026, 1:01:46 PM".

## Alternatives considered
- **A component library** (MUI, shadcn/ui). It would mean rewriting working screens for a look the
  tokens already give, and more code to download.
- **A light theme as well.** Useful later, and the tokens make it cheaper, but it doubles what each
  screen must be checked for.
- **Dropping the Home warnings with the old block.** They catch stale data, so they were kept.

## Consequences
- New screens should use `surface`, `card-title`, `WorkspaceTitle` and the tokens, not new colours.
- Home no longer links to Decision review, Missed opportunities and Journal; they are in the Review
  desk, one click away in the menu.
- The top bar loads 25 hourly candles per market each minute.
