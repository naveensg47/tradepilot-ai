# ADR-0017: TradingView-style chart on Lightweight Charts with our own candles and AI overlays

**Status:** Accepted (Phase 2a, 2026-12-07)

## Context
Naveen asked for a TradingView chart on Instrument detail. Two problems in the Phase 1 chart also
had to be fixed:
1. It drew only the ticks seen since the page opened, so it started empty.
2. Prices showed raw decimals, such as 46,460.57075073.

The chart must also show what the AI did. That means a marker on each decision's candle, and the
signal's entry, stop and targets as lines. Without these, the user cannot check the AI against the
market.

TradingView offers three products:

| Option | What it is | Data | Can draw our signals | Cost and terms |
|---|---|---|---|---|
| **Embed widget** (Advanced Real-Time Chart widget) | An iframe with TradingView's full chart UI | TradingView's own feed and symbols | No: the iframe cannot be given our markers, levels or Delta's testnet candles | Free, shows TradingView branding and links |
| **Advanced Charts** (charting library) | The full TradingView UI as a library we host, fed by our own datafeed | Ours | Yes, through its API | Free licence on request, but only for public-facing products of a company. It is a private repository that TradingView must approve. It is not offered for personal or in-development tools |
| **Lightweight Charts** | TradingView's open-source charting core (Apache 2.0), already used since Phase 1 | Ours | Yes: markers, price lines, panes | Free; keep the TradingView attribution logo (on by default) |

## Decision
Build the TradingView look on **Lightweight Charts 5**, fed by our own candles:
- **Candle history from the backend.** It uses `GET /api/v1/market/candles/{symbol}`: stored 1h candles, with other timeframes fetched from Delta. The chart folds live prices into the newest candle and reloads the history every minute.
- **Timeframe switch:** 5m, 15m, 1h, 4h and 1D.
- **Volume** in its own pane under the price pane.
- **Indicators:** EMA 20, 50 and 200, computed in the browser with the same formula ta4j uses on the backend. They can be switched on and off.
- **AI overlays:**
  - an arrow on the candle of each signal;
  - optionally, a dot on each skipped candle;
  - entry, stop and three target lines for the latest signal on Instrument detail, or for the open decision on AI Insights.
- **Precision:** the price axis and every price shown use the instrument's tick size.

## Alternatives
- **Embed widget:** it would look exactly like TradingView. But it shows TradingView's prices, not Delta's testnet candles that our decisions use. It also cannot draw our signals, so the user could not see what the AI did. It could be added later as a read-only "market overview" if wanted.
- **Advanced Charts:** this is the best fit for drawing tools (trend lines, Fibonacci) and has more than 100 indicators. We would have to apply for access, the terms target companies with a public product, and the library is large. Revisit it at Phase 6 (going live) if drawing tools become important. The datafeed would be the same `/candles` endpoint, so little is lost by starting with Lightweight Charts.
- **Another library** (ECharts, Highcharts Stock, ApexCharts): this would mean a second charting style, a less trading-specific feature set, and for Highcharts a commercial licence.

## Consequences
- Indicators beyond EMA (RSI, MACD panes) are added as more panes when needed. The backend values on AI Insights remain the source of truth for what the AI saw.
- Drawing tools are not available. That fits the product: the autopilot trades, and the user reviews.
- The chart component is imperative. React creates it once and pushes data into it, and a live tick updates only the newest bar.
