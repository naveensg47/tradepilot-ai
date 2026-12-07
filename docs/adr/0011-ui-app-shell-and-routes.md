# ADR-0011: Web UI navigation: one app shell with a left sidebar and URL routes

**Status:** Accepted (built in Phase 2a: React Router, shell with sidebar, protected routes)

## Context
Phase 1 built a single page (live prices). The product needs about ten pages (sitemap in
`docs/design/TradePilot-UI-Sitemap-Wireframes.docx`): dashboard, markets, instrument detail, trade,
positions and orders, AI insights, strategies, reports and settings, plus sign-in. Without a plan each
phase would invent its own navigation. Users switch between these pages constantly while trading,
and alerts (Telegram) must be able to link straight to one signal.

## Decision
- **One app shell** for every signed-in page: top bar (search, TESTNET badge, live status,
  notifications, user menu) and a **left sidebar** with the eight main pages. Pages render inside it.
- **Every page has a URL** (`/markets/BTCUSD`, `/insights/41`, `/settings/risk`), handled by
  client-side routing with **React Router**, added in Phase 2 when the second page arrives.
- **Protected routes:** without a session every URL except `/login` and `/signup` redirects to
  `/login`, then back.
- **Pages appear with their backend:** a sidebar entry is hidden until its page is built.
- **Wireframes are generated** from `docs/design/tools/make_wireframes.py` (one shared shell, SVG
  output, PNG via the headless Chrome the Mermaid step already uses), so they are reviewed as diffs.

## Alternatives
- *Top navigation bar:* fine for 4-5 items; eight pages plus labels do not fit well, and trading
  layouts need the full width for charts more than the full height.
- *Single page with tabs or modals, no URLs:* simpler at first, but Back, bookmarks and deep links
  from alerts do not work.
- *TanStack Router:* fully type-safe routes and fits TanStack Query, but younger and less common;
  React Router is the mainstream choice and the one most worth learning first. Revisit if route
  typing becomes a pain.
- *Wireframes in a design tool (Figma, Excalidraw):* nicer to draw, but binary or external files that
  drift from the repo and cannot be reviewed in a PR. *Mermaid block diagrams* were tried and
  cannot lay out a page reliably.

## Consequences
- Phase 2 frontend wraps the existing Markets page in the shell and adds the router; the Markets
  components stay as they are.
- Each later phase adds a route and a sidebar entry, plus its page.
- Rebuilding the design docs now needs Python 3 and Chrome or Chromium (both free).
